package com.seogeo.content;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContentVersionRepository extends JpaRepository<ContentVersion, UUID> {

    Optional<ContentVersion> findByContentItemIdAndVersion(UUID contentItemId, int version);

    List<ContentVersion> findAllByContentItemIdAndTenantIdOrderByVersionDesc(UUID contentItemId, UUID tenantId);
}
