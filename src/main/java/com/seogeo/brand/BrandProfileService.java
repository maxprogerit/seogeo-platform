package com.seogeo.brand;

import com.seogeo.common.ConflictException;
import com.seogeo.common.NotFoundException;
import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.CrawlJobRepository;
import com.seogeo.crawl.CrawlStatus;
import com.seogeo.jobs.JobQueue;
import com.seogeo.site.Site;
import com.seogeo.site.SiteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BrandProfileService {

    private final BrandProfileRepository profiles;
    private final CrawlJobRepository crawlJobs;
    private final SiteService siteService;
    private final JobQueue jobQueue;
    private final JsonMapper json;

    public BrandProfileService(BrandProfileRepository profiles, CrawlJobRepository crawlJobs,
                               SiteService siteService, JobQueue jobQueue, JsonMapper json) {
        this.profiles = profiles;
        this.crawlJobs = crawlJobs;
        this.siteService = siteService;
        this.jobQueue = jobQueue;
        this.json = json;
    }

    /** Queues AI generation from the site's latest completed crawl. */
    @Transactional
    public BrandProfile generate(UUID tenantId, UUID siteId) {
        Site site = siteService.get(tenantId, siteId);
        CrawlJob crawl = crawlJobs.findFirstByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(
                        tenantId, site.getId(), CrawlStatus.COMPLETED)
                .orElseThrow(() -> new ConflictException("Crawl the site first"));
        if (profiles.existsBySiteIdAndStatusIn(site.getId(),
                EnumSet.of(BrandProfile.Status.QUEUED, BrandProfile.Status.RUNNING))) {
            throw new ConflictException("A brand profile is already being generated for this site");
        }
        BrandProfile p = profiles.save(BrandProfile.queued(tenantId, site.getId(),
                profiles.maxVersion(site.getId()) + 1, crawl.getId()));
        jobQueue.enqueue(BrandProfileJobHandler.TYPE, tenantId, Map.of("brandProfileId", p.getId().toString()));
        return p;
    }

    /** A user correction becomes a new version; AI history is kept. */
    @Transactional
    public BrandProfile saveUserEdit(UUID tenantId, UUID siteId, BrandProfileData data) {
        Site site = siteService.get(tenantId, siteId);
        return profiles.save(BrandProfile.userEdit(tenantId, site.getId(),
                profiles.maxVersion(site.getId()) + 1, json.writeValueAsString(data)));
    }

    @Transactional(readOnly = true)
    public BrandProfile current(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return profiles.findFirstByTenantIdAndSiteIdAndStatusOrderByVersionDesc(tenantId, siteId,
                        BrandProfile.Status.READY)
                .orElseThrow(() -> new NotFoundException("No brand profile for this site yet"));
    }

    @Transactional(readOnly = true)
    public List<BrandProfile> versions(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return profiles.findAllByTenantIdAndSiteIdOrderByVersionDesc(tenantId, siteId);
    }

    @Transactional(readOnly = true)
    public BrandProfile get(UUID tenantId, UUID id) {
        return profiles.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Brand profile not found"));
    }

    public BrandProfileData parse(BrandProfile p) {
        return p.getProfile() == null ? null : json.readValue(p.getProfile(), BrandProfileData.class);
    }
}
