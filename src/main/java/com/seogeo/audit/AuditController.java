package com.seogeo.audit;

import com.seogeo.auth.CurrentUser;
import com.seogeo.crawl.CrawlService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
public class AuditController {

    private final AuditService auditService;
    private final CrawlService crawlService;
    private final CurrentUser currentUser;

    public AuditController(AuditService auditService, CrawlService crawlService, CurrentUser currentUser) {
        this.auditService = auditService;
        this.crawlService = crawlService;
        this.currentUser = currentUser;
    }

    /** Re-run the audit on an existing crawl (e.g. after rules were improved). */
    @PostMapping("/api/crawls/{crawlId}/audits")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AuditDtos.AuditSummary rerun(@PathVariable UUID crawlId) {
        return AuditDtos.AuditSummary.from(
                auditService.enqueueFor(crawlService.get(currentUser.tenantId(), crawlId)));
    }

    @GetMapping("/api/sites/{siteId}/audits")
    public List<AuditDtos.AuditSummary> list(@PathVariable UUID siteId) {
        return auditService.listForSite(currentUser.tenantId(), siteId).stream()
                .map(AuditDtos.AuditSummary::from).toList();
    }

    @GetMapping("/api/sites/{siteId}/audits/latest")
    public AuditDtos.AuditReport latest(@PathVariable UUID siteId) {
        UUID tenantId = currentUser.tenantId();
        Audit audit = auditService.latestCompleted(tenantId, siteId);
        return AuditDtos.AuditReport.of(audit, auditService.issues(tenantId, audit.getId()));
    }

    @GetMapping("/api/audits/{auditId}")
    public AuditDtos.AuditReport get(@PathVariable UUID auditId) {
        UUID tenantId = currentUser.tenantId();
        return AuditDtos.AuditReport.of(auditService.get(tenantId, auditId), auditService.issues(tenantId, auditId));
    }
}
