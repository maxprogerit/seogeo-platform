package com.seogeo.geo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GeoRunRepository extends JpaRepository<GeoRun, UUID> {

    Optional<GeoRun> findByIdAndTenantId(UUID id, UUID tenantId);

    List<GeoRun> findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(UUID tenantId, UUID siteId);

    boolean existsBySiteIdAndStatusIn(UUID siteId, Collection<GeoRun.Status> statuses);

    boolean existsBySiteIdAndCreatedAtAfter(UUID siteId, Instant after);
}
