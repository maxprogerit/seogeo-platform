package com.seogeo.crawl;

import com.seogeo.common.ConflictException;
import com.seogeo.common.NotFoundException;
import com.seogeo.jobs.JobQueue;
import com.seogeo.site.Site;
import com.seogeo.site.SiteService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CrawlService {

    private final SiteService siteService;
    private final CrawlJobRepository crawlJobs;
    private final PageRepository pages;
    private final JobQueue jobQueue;
    private final CrawlerProperties props;

    public CrawlService(SiteService siteService, CrawlJobRepository crawlJobs, PageRepository pages,
                        JobQueue jobQueue, CrawlerProperties props) {
        this.siteService = siteService;
        this.crawlJobs = crawlJobs;
        this.pages = pages;
        this.jobQueue = jobQueue;
        this.props = props;
    }

    /** Creates the crawl record and its queue job in one transaction. */
    @Transactional
    public CrawlJob start(UUID tenantId, UUID siteId, Integer requestedMaxPages) {
        Site site = siteService.get(tenantId, siteId);
        if (crawlJobs.existsBySiteIdAndStatusIn(site.getId(), EnumSet.of(CrawlStatus.QUEUED, CrawlStatus.RUNNING))) {
            throw new ConflictException("A crawl is already in progress for this site");
        }
        int maxPages = requestedMaxPages == null ? props.defaultMaxPages()
                : Math.clamp(requestedMaxPages, 1, props.hardMaxPages());
        CrawlJob job = crawlJobs.save(new CrawlJob(tenantId, site.getId(), maxPages));
        jobQueue.enqueue(CrawlJobHandler.TYPE, tenantId, Map.of("crawlJobId", job.getId().toString()));
        return job;
    }

    @Transactional(readOnly = true)
    public List<CrawlJob> listForSite(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return crawlJobs.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, siteId);
    }

    @Transactional(readOnly = true)
    public CrawlJob get(UUID tenantId, UUID crawlId) {
        return crawlJobs.findByIdAndTenantId(crawlId, tenantId)
                .orElseThrow(() -> new NotFoundException("Crawl not found"));
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<Page> pages(UUID tenantId, UUID crawlId, Pageable pageable) {
        get(tenantId, crawlId);
        return pages.findAllByTenantIdAndCrawlJobIdOrderByDepthAscUrlAsc(tenantId, crawlId, pageable);
    }
}
