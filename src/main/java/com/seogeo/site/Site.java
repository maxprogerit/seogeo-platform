package com.seogeo.site;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sites")
public class Site {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false)
    private String url;

    @Column(nullable = false)
    private String host;

    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_mode", nullable = false)
    private ReviewMode reviewMode = ReviewMode.APPROVE_ALL;

    @Column(name = "spot_check_percent", nullable = false)
    private int spotCheckPercent = 20;

    @Enumerated(EnumType.STRING)
    @Column(name = "publish_status", nullable = false)
    private PublishStatus publishStatus = PublishStatus.DRAFT;

    @Column(name = "geo_enabled", nullable = false)
    private boolean geoEnabled;

    @Column(name = "geo_samples", nullable = false)
    private int geoSamples = 3;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Site() {
    }

    public Site(UUID tenantId, String url, String host, String name) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.url = url;
        this.host = host;
        this.name = name;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getUrl() { return url; }
    public String getHost() { return host; }
    public String getName() { return name; }
    public Instant getCreatedAt() { return createdAt; }
    public ReviewMode getReviewMode() { return reviewMode; }
    public int getSpotCheckPercent() { return spotCheckPercent; }
    public PublishStatus getPublishStatus() { return publishStatus; }

    public boolean isGeoEnabled() { return geoEnabled; }
    public int getGeoSamples() { return geoSamples; }

    public void updateGeoSettings(boolean enabled, int samples) {
        this.geoEnabled = enabled;
        this.geoSamples = samples;
    }

    public void updateSettings(ReviewMode reviewMode, int spotCheckPercent, PublishStatus publishStatus) {
        this.reviewMode = reviewMode;
        this.spotCheckPercent = spotCheckPercent;
        this.publishStatus = publishStatus;
    }
}
