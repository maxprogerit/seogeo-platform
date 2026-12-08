package com.seogeo.brand;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One immutable version of a site's brand profile, produced by the AI or edited by a user. */
@Entity
@Table(name = "brand_profiles")
public class BrandProfile {

    public enum Status { QUEUED, RUNNING, READY, FAILED }

    public enum Source { AI, USER }

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Column(nullable = false)
    private int version;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source;
    @Column(name = "crawl_job_id")
    private UUID crawlJobId;
    /** Raw JSON matching schemas/brand-profile.json. */
    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String profile;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false)
    private String[] warnings = new String[0];
    @Column(name = "prompt_version")
    private String promptVersion;
    private String model;
    private String error;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BrandProfile() {
    }

    private BrandProfile(UUID tenantId, UUID siteId, int version, Status status, Source source) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.version = version;
        this.status = status;
        this.source = source;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    static BrandProfile queued(UUID tenantId, UUID siteId, int version, UUID crawlJobId) {
        BrandProfile p = new BrandProfile(tenantId, siteId, version, Status.QUEUED, Source.AI);
        p.crawlJobId = crawlJobId;
        p.promptVersion = BrandProfileGenerator.PROMPT_VERSION;
        return p;
    }

    static BrandProfile userEdit(UUID tenantId, UUID siteId, int version, String profileJson) {
        BrandProfile p = new BrandProfile(tenantId, siteId, version, Status.READY, Source.USER);
        p.profile = profileJson;
        return p;
    }

    void start() {
        status = Status.RUNNING;
        error = null;
        updatedAt = Instant.now();
    }

    void ready(String profileJson, List<String> warnings, String model) {
        status = Status.READY;
        profile = profileJson;
        this.warnings = warnings.toArray(String[]::new);
        this.model = model;
        updatedAt = Instant.now();
    }

    void fail(String message) {
        status = Status.FAILED;
        error = message;
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getSiteId() { return siteId; }
    public int getVersion() { return version; }
    public Status getStatus() { return status; }
    public Source getSource() { return source; }
    public UUID getCrawlJobId() { return crawlJobId; }
    public String getProfile() { return profile; }
    public List<String> getWarnings() { return warnings == null ? List.of() : List.of(warnings); }
    public String getPromptVersion() { return promptVersion; }
    public String getModel() { return model; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
}
