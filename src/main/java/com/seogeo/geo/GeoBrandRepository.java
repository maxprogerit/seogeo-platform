package com.seogeo.geo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GeoBrandRepository extends JpaRepository<GeoBrand, UUID> {

    List<GeoBrand> findAllByTenantIdAndSiteIdOrderByOwnDescNameAsc(UUID tenantId, UUID siteId);

    Optional<GeoBrand> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<GeoBrand> findBySiteIdAndOwnTrue(UUID siteId);
}
