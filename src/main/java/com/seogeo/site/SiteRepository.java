package com.seogeo.site;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Every finder is tenant-scoped: never expose a bare findById to controllers. */
public interface SiteRepository extends JpaRepository<Site, UUID> {

    List<Site> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<Site> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Site> findAllByGeoEnabledTrue();

    boolean existsByTenantIdAndHost(UUID tenantId, String host);
}
