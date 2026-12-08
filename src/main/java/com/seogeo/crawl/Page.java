package com.seogeo.crawl;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One fetched URL within a crawl, with the on-page facts the audit works from. */
@Entity
@Table(name = "pages")
public class Page {

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Column(name = "crawl_job_id", nullable = false)
    private UUID crawlJobId;
    @Column(nullable = false)
    private String url;
    private int depth;
    @Column(name = "status_code")
    private Integer statusCode;
    @Column(name = "content_type")
    private String contentType;
    private String title;
    @Column(name = "meta_description")
    private String metaDescription;
    private String h1;
    @Column(name = "h1_count")
    private Integer h1Count;
    private String canonical;
    @Column(name = "meta_robots")
    private String metaRobots;
    private Boolean indexable;
    @Column(name = "word_count")
    private Integer wordCount;
    @Column(name = "internal_links")
    private Integer internalLinks;
    @Column(name = "external_links")
    private Integer externalLinks;
    @Column(name = "has_json_ld")
    private Boolean hasJsonLd;
    @Column(name = "response_ms")
    private Integer responseMs;
    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    protected Page() {
    }

    public Page(CrawlJob job, PageSnapshot s) {
        this.id = UUID.randomUUID();
        this.tenantId = job.getTenantId();
        this.siteId = job.getSiteId();
        this.crawlJobId = job.getId();
        this.url = s.url();
        this.depth = s.depth();
        this.statusCode = s.statusCode();
        this.contentType = s.contentType();
        this.title = s.title();
        this.metaDescription = s.metaDescription();
        this.h1 = s.h1();
        this.h1Count = s.h1Count();
        this.canonical = s.canonical();
        this.metaRobots = s.metaRobots();
        this.indexable = s.indexable();
        this.wordCount = s.wordCount();
        this.internalLinks = s.internalLinks();
        this.externalLinks = s.externalLinks();
        this.hasJsonLd = s.hasJsonLd();
        this.responseMs = s.responseMs();
        this.fetchedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getUrl() { return url; }
    public int getDepth() { return depth; }
    public Integer getStatusCode() { return statusCode; }
    public String getContentType() { return contentType; }
    public String getTitle() { return title; }
    public String getMetaDescription() { return metaDescription; }
    public String getH1() { return h1; }
    public Integer getH1Count() { return h1Count; }
    public String getCanonical() { return canonical; }
    public String getMetaRobots() { return metaRobots; }
    public Boolean getIndexable() { return indexable; }
    public Integer getWordCount() { return wordCount; }
    public Integer getInternalLinks() { return internalLinks; }
    public Integer getExternalLinks() { return externalLinks; }
    public Boolean getHasJsonLd() { return hasJsonLd; }
    public Integer getResponseMs() { return responseMs; }
}
