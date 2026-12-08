package com.seogeo.geo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GeoPromptRepository extends JpaRepository<GeoPrompt, UUID> {

    List<GeoPrompt> findAllByTenantIdAndSiteIdOrderByCreatedAt(UUID tenantId, UUID siteId);

    List<GeoPrompt> findAllByTenantIdAndSiteIdAndActiveTrueOrderByCreatedAt(UUID tenantId, UUID siteId);

    Optional<GeoPrompt> findByIdAndTenantId(UUID id, UUID tenantId);

    long countByTenantIdAndSiteIdAndActiveTrue(UUID tenantId, UUID siteId);
}
