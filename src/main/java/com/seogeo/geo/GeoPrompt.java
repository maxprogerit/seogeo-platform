package com.seogeo.geo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "geo_prompts")
public class GeoPrompt {

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Column(nullable = false)
    private String text;
    private String intent;
    @Column(nullable = false)
    private String source;
    @Column(nullable = false)
    private boolean active;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GeoPrompt() {
    }

    public GeoPrompt(UUID tenantId, UUID siteId, String text, String intent, String source) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.text = text;
        this.intent = intent;
        this.source = source;
        this.active = true;
        this.createdAt = Instant.now();
    }

    void update(String text, boolean active) {
        this.text = text;
        this.active = active;
    }

    public UUID getId() { return id; }
    public UUID getSiteId() { return siteId; }
    public String getText() { return text; }
    public String getIntent() { return intent; }
    public String getSource() { return source; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
}
