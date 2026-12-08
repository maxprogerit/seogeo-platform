package com.seogeo.crawl;

import com.seogeo.audit.AuditService;
import com.seogeo.jobs.ClaimedJob;
import com.seogeo.jobs.JobHandler;
import com.seogeo.jobs.JobQueue;
import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Runs a crawl outside any long transaction; each page is persisted as it is fetched. */
@Component
public class CrawlJobHandler implements JobHandler {

    public static final String TYPE = "crawl";
    private static final Logger log = LoggerFactory.getLogger(CrawlJobHandler.class);
    private static final int PROGRESS_EVERY = 10;

    record Payload(String crawlJobId) {
    }

    private final JobQueue queue;
    private final CrawlJobRepository crawlJobs;
    private final PageRepository pages;
    private final SiteRepository sites;
    private final Crawler crawler;
    private final TransactionTemplate tx;
    private final AuditService auditService;

    public CrawlJobHandler(JobQueue queue, CrawlJobRepository crawlJobs, PageRepository pages,
                           SiteRepository sites, Crawler crawler, TransactionTemplate tx,
                           AuditService auditService) {
        this.auditService = auditService;
        this.queue = queue;
        this.crawlJobs = crawlJobs;
        this.pages = pages;
        this.sites = sites;
        this.crawler = crawler;
        this.tx = tx;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void handle(ClaimedJob job) throws Exception {
        UUID crawlId = UUID.fromString(queue.readPayload(job, Payload.class).crawlJobId());

        // Idempotent restart: a retried job wipes the pages of its previous attempt.
        CrawlJob crawl = tx.execute(s -> {
            CrawlJob c = crawlJobs.findById(crawlId).orElseThrow();
            pages.deleteAllByCrawlJobId(c.getId());
            c.start();
            return crawlJobs.save(c);
        });
        Site site = sites.findByIdAndTenantId(crawl.getSiteId(), crawl.getTenantId()).orElseThrow();

        AtomicInteger count = new AtomicInteger();
        try {
            int total = crawler.crawl(URI.create(site.getUrl()), crawl.getMaxPages(), snap -> {
                pages.save(new Page(crawl, snap));
                if (count.incrementAndGet() % PROGRESS_EVERY == 0) {
                    crawlJobs.updateProgress(crawl.getId(), count.get());
                }
            });
            // Completing the crawl and queueing its audit commit together.
            tx.executeWithoutResult(s -> {
                CrawlJob c = crawlJobs.findById(crawlId).orElseThrow();
                c.complete(total);
                auditService.enqueueFor(c);
            });
            log.info("Crawl {} of {} finished: {} pages", crawlId, site.getHost(), total);
        } catch (Exception e) {
            tx.executeWithoutResult(s -> crawlJobs.findById(crawlId).ifPresent(c -> c.fail(e.getMessage())));
            throw e;
        }
    }
}
