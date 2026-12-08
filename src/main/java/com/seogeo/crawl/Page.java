package com.seogeo.crawl;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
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
    @Column(name = "html_lang")
    private String htmlLang;
    @Column(name = "has_viewport")
    private Boolean hasViewport;
    @Column(name = "h2_count")
    private Integer h2Count;
    @Column(name = "image_count")
    private Integer imageCount;
    @Column(name = "images_missing_alt")
    private Integer imagesMissingAlt;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "schema_types")
    private String[] schemaTypes;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "outlinks")
    private String[] outlinks;
    @Column(name = "content_text")
    private String contentText;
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
        this.htmlLang = s.htmlLang();
        this.hasViewport = s.hasViewport();
        this.h2Count = s.h2Count();
        this.imageCount = s.imageCount();
        this.imagesMissingAlt = s.imagesMissingAlt();
        this.schemaTypes = s.schemaTypes() == null ? new String[0] : s.schemaTypes().toArray(String[]::new);
        this.outlinks = s.outlinks() == null ? new String[0] : s.outlinks().toArray(String[]::new);
        this.contentText = s.contentText();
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
    public String getContentText() { return contentText; }
    public String getHtmlLang() { return htmlLang; }
    public Boolean getHasViewport() { return hasViewport; }
    public Integer getH2Count() { return h2Count; }
    public Integer getImageCount() { return imageCount; }
    public Integer getImagesMissingAlt() { return imagesMissingAlt; }
    public List<String> getSchemaTypes() { return schemaTypes == null ? List.of() : List.of(schemaTypes); }
    public List<String> getOutlinks() { return outlinks == null ? List.of() : List.of(outlinks); }
}
