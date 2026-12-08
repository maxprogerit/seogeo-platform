package com.seogeo.cms;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "cms_connections")
public class CmsConnection {

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Column(nullable = false)
    private String type;
    @Column(name = "base_url", nullable = false)
    private String baseUrl;
    @Column(nullable = false)
    private String username;
    @Column(name = "secret_encrypted", nullable = false)
    private String secretEncrypted;
    @Column(name = "verified_at")
    private Instant verifiedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CmsConnection() {
    }

    public CmsConnection(UUID tenantId, UUID siteId, String baseUrl, String username, String secretEncrypted) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.type = "WORDPRESS";
        this.baseUrl = baseUrl;
        this.username = username;
        this.secretEncrypted = secretEncrypted;
        this.verifiedAt = Instant.now();
        this.createdAt = verifiedAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getSiteId() { return siteId; }
    public String getType() { return type; }
    public String getBaseUrl() { return baseUrl; }
    public String getUsername() { return username; }
    public String getSecretEncrypted() { return secretEncrypted; }
    public Instant getVerifiedAt() { return verifiedAt; }
}
