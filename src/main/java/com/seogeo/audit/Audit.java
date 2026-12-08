package com.seogeo.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audits")
public class Audit {

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Column(name = "crawl_job_id", nullable = false)
    private UUID crawlJobId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuditStatus status;
    private Integer score;
    @Column(name = "technical_score")
    private Integer technicalScore;
    @Column(name = "on_page_score")
    private Integer onPageScore;
    @Column(name = "ai_score")
    private Integer aiScore;
    @Column(name = "pages_analyzed")
    private Integer pagesAnalyzed;
    private String error;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "completed_at")
    private Instant completedAt;

    protected Audit() {
    }

    public Audit(UUID tenantId, UUID siteId, UUID crawlJobId) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.crawlJobId = crawlJobId;
        this.status = AuditStatus.QUEUED;
        this.createdAt = Instant.now();
    }

    public void start() {
        status = AuditStatus.RUNNING;
        error = null;
    }

    public void complete(AuditOutcome o, int pages) {
        status = AuditStatus.COMPLETED;
        score = o.score();
        technicalScore = o.technicalScore();
        onPageScore = o.onPageScore();
        aiScore = o.aiScore();
        pagesAnalyzed = pages;
        completedAt = Instant.now();
    }

    public void fail(String message) {
        status = AuditStatus.FAILED;
        error = message;
        completedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getSiteId() { return siteId; }
    public UUID getCrawlJobId() { return crawlJobId; }
    public AuditStatus getStatus() { return status; }
    public Integer getScore() { return score; }
    public Integer getTechnicalScore() { return technicalScore; }
    public Integer getOnPageScore() { return onPageScore; }
    public Integer getAiScore() { return aiScore; }
    public Integer getPagesAnalyzed() { return pagesAnalyzed; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
}
