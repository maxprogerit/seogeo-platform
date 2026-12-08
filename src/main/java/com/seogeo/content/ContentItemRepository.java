package com.seogeo.content;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContentItemRepository extends JpaRepository<ContentItem, UUID> {

    Optional<ContentItem> findByIdAndTenantId(UUID id, UUID tenantId);

    List<ContentItem> findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(UUID tenantId, UUID siteId);

    List<ContentItem> findAllByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(UUID tenantId, UUID siteId,
                                                                             ContentStatus status);
}
