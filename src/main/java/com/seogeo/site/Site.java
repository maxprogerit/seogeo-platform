package com.seogeo.site;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
}
