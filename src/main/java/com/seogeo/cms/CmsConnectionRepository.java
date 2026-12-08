package com.seogeo.cms;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CmsConnectionRepository extends JpaRepository<CmsConnection, UUID> {

    Optional<CmsConnection> findBySiteIdAndTenantId(UUID siteId, UUID tenantId);
}
