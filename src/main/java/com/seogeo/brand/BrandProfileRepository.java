package com.seogeo.brand;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BrandProfileRepository extends JpaRepository<BrandProfile, UUID> {

    Optional<BrandProfile> findByIdAndTenantId(UUID id, UUID tenantId);

    List<BrandProfile> findAllByTenantIdAndSiteIdOrderByVersionDesc(UUID tenantId, UUID siteId);

    Optional<BrandProfile> findFirstByTenantIdAndSiteIdAndStatusOrderByVersionDesc(UUID tenantId, UUID siteId,
                                                                                  BrandProfile.Status status);

    boolean existsBySiteIdAndStatusIn(UUID siteId, Collection<BrandProfile.Status> statuses);

    @Query("select coalesce(max(b.version), 0) from BrandProfile b where b.siteId = :siteId")
    int maxVersion(UUID siteId);
}
