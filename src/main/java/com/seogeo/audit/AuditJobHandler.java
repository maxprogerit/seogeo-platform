package com.seogeo.audit;

import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.CrawlJobRepository;
import com.seogeo.crawl.Page;
import com.seogeo.crawl.PageRepository;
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
import java.util.List;
import java.util.UUID;

@Component
public class AuditJobHandler implements JobHandler {

    public static final String TYPE = "audit";
    private static final Logger log = LoggerFactory.getLogger(AuditJobHandler.class);

    record Payload(String auditId) {
    }

    private final JobQueue queue;
    private final AuditRepository audits;
    private final AuditIssueRepository issues;
    private final CrawlJobRepository crawlJobs;
    private final PageRepository pages;
    private final SiteRepository sites;
    private final SiteResourceLoader resourceLoader;
    private final AuditEngine engine;
    private final TransactionTemplate tx;

    public AuditJobHandler(JobQueue queue, AuditRepository audits, AuditIssueRepository issues,
                           CrawlJobRepository crawlJobs, PageRepository pages, SiteRepository sites,
                           SiteResourceLoader resourceLoader, AuditEngine engine, TransactionTemplate tx) {
        this.queue = queue;
        this.audits = audits;
        this.issues = issues;
        this.crawlJobs = crawlJobs;
        this.pages = pages;
        this.sites = sites;
        this.resourceLoader = resourceLoader;
        this.engine = engine;
        this.tx = tx;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void handle(ClaimedJob job) {
        UUID auditId = UUID.fromString(queue.readPayload(job, Payload.class).auditId());
        Audit audit = tx.execute(s -> {
            Audit a = audits.findById(auditId).orElseThrow();
            a.start();
            return a;
        });
        try {
            CrawlJob crawl = crawlJobs.findById(audit.getCrawlJobId()).orElseThrow();
            Site site = sites.findByIdAndTenantId(audit.getSiteId(), audit.getTenantId()).orElseThrow();
            List<AuditInput.AuditPage> auditPages = pages.findAllByCrawlJobId(crawl.getId()).stream()
                    .map(AuditJobHandler::toAuditPage).toList();

            URI root = URI.create(site.getUrl());
            AuditInput input = new AuditInput(site.getUrl(), auditPages, resourceLoader.load(root),
                    crawl.getPagesCrawled() >= crawl.getMaxPages());
            AuditOutcome outcome = engine.run(input);

            tx.executeWithoutResult(s -> {
                Audit a = audits.findById(auditId).orElseThrow();
                issues.deleteAllByAuditId(auditId);
                issues.saveAll(outcome.findings().stream().map(f -> new AuditIssue(a, f)).toList());
                a.complete(outcome, auditPages.size());
            });
            log.info("Audit {} for {}: score {} ({} issues)", auditId, site.getHost(), outcome.score(),
                    outcome.findings().size());
        } catch (RuntimeException e) {
            tx.executeWithoutResult(s -> audits.findById(auditId).ifPresent(a -> a.fail(e.getMessage())));
            throw e;
        }
    }

    static AuditInput.AuditPage toAuditPage(Page p) {
        return new AuditInput.AuditPage(p.getUrl(), p.getDepth(), p.getStatusCode(), p.getContentType(),
                p.getResponseMs(), p.getTitle(), p.getMetaDescription(), p.getH1Count(), p.getCanonical(),
                p.getIndexable(), p.getWordCount(), p.getSchemaTypes(), p.getHtmlLang(), p.getHasViewport(),
                p.getImagesMissingAlt(), p.getOutlinks());
    }
}
