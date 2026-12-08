package com.seogeo.geo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A brand whose mentions we count: the customer's own (exactly one per site) or a competitor. */
@Entity
@Table(name = "geo_brands")
public class GeoBrand {

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Column(nullable = false)
    private String name;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false)
    private String[] aliases;
    private String domain;
    @Column(name = "is_own", nullable = false)
    private boolean own;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GeoBrand() {
    }

    public GeoBrand(UUID tenantId, UUID siteId, String name, List<String> aliases, String domain, boolean own) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.name = name;
        this.aliases = aliases.toArray(String[]::new);
        this.domain = domain;
        this.own = own;
        this.createdAt = Instant.now();
    }

    void update(String name, List<String> aliases, String domain) {
        this.name = name;
        this.aliases = aliases.toArray(String[]::new);
        this.domain = domain;
    }

    public UUID getId() { return id; }
    public UUID getSiteId() { return siteId; }
    public String getName() { return name; }
    public List<String> getAliases() { return aliases == null ? List.of() : List.of(aliases); }
    public String getDomain() { return domain; }
    public boolean isOwn() { return own; }
    public Instant getCreatedAt() { return createdAt; }
}
