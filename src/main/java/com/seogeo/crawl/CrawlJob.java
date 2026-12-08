package com.seogeo.crawl;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "crawl_jobs")
public class CrawlJob {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "site_id", nullable = false)
    private UUID siteId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CrawlStatus status;

    @Column(name = "max_pages", nullable = false)
    private int maxPages;

    @Column(name = "pages_crawled", nullable = false)
    private int pagesCrawled;

    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected CrawlJob() {
    }

    public CrawlJob(UUID tenantId, UUID siteId, int maxPages) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.maxPages = maxPages;
        this.status = CrawlStatus.QUEUED;
        this.createdAt = Instant.now();
    }

    public void start() {
        status = CrawlStatus.RUNNING;
        startedAt = Instant.now();
        finishedAt = null;
        error = null;
        pagesCrawled = 0;
    }

    public void complete(int pages) {
        status = CrawlStatus.COMPLETED;
        pagesCrawled = pages;
        finishedAt = Instant.now();
    }

    public void fail(String message) {
        status = CrawlStatus.FAILED;
        error = message;
        finishedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getSiteId() { return siteId; }
    public CrawlStatus getStatus() { return status; }
    public int getMaxPages() { return maxPages; }
    public int getPagesCrawled() { return pagesCrawled; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
