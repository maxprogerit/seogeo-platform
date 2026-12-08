package com.seogeo.audit;

import com.seogeo.common.ConflictException;
import com.seogeo.common.NotFoundException;
import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.CrawlStatus;
import com.seogeo.jobs.JobQueue;
import com.seogeo.site.SiteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuditService {

    private final AuditRepository audits;
    private final AuditIssueRepository issues;
    private final SiteService siteService;
    private final JobQueue jobQueue;

    public AuditService(AuditRepository audits, AuditIssueRepository issues, SiteService siteService,
                        JobQueue jobQueue) {
        this.audits = audits;
        this.issues = issues;
        this.siteService = siteService;
        this.jobQueue = jobQueue;
    }

    /** Called inside the transaction that completes a crawl, and by the "re-run audit" endpoint. */
    @Transactional
    public Audit enqueueFor(CrawlJob crawl) {
        if (crawl.getStatus() != CrawlStatus.COMPLETED) {
            throw new ConflictException("Crawl is not completed");
        }
        Audit audit = audits.save(new Audit(crawl.getTenantId(), crawl.getSiteId(), crawl.getId()));
        jobQueue.enqueue(AuditJobHandler.TYPE, crawl.getTenantId(), Map.of("auditId", audit.getId().toString()));
        return audit;
    }

    @Transactional(readOnly = true)
    public Audit get(UUID tenantId, UUID auditId) {
        return audits.findByIdAndTenantId(auditId, tenantId)
                .orElseThrow(() -> new NotFoundException("Audit not found"));
    }

    @Transactional(readOnly = true)
    public List<AuditIssue> issues(UUID tenantId, UUID auditId) {
        get(tenantId, auditId);
        return issues.findAllByAuditIdAndTenantId(auditId, tenantId);
    }

    @Transactional(readOnly = true)
    public List<Audit> listForSite(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return audits.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, siteId);
    }

    @Transactional(readOnly = true)
    public Audit latestCompleted(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return audits.findFirstByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(tenantId, siteId,
                        AuditStatus.COMPLETED)
                .orElseThrow(() -> new NotFoundException("No completed audit for this site yet"));
    }
}
