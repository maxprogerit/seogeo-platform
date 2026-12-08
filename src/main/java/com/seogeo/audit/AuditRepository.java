package com.seogeo.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditRepository extends JpaRepository<Audit, UUID> {

    Optional<Audit> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Audit> findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(UUID tenantId, UUID siteId);

    Optional<Audit> findFirstByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(UUID tenantId, UUID siteId,
                                                                             AuditStatus status);
}
