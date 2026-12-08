package com.seogeo.crawl;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CrawlJobRepository extends JpaRepository<CrawlJob, UUID> {

    Optional<CrawlJob> findByIdAndTenantId(UUID id, UUID tenantId);

    List<CrawlJob> findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(UUID tenantId, UUID siteId);

    Optional<CrawlJob> findFirstByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(UUID tenantId, UUID siteId,
                                                                                CrawlStatus status);

    boolean existsBySiteIdAndStatusIn(UUID siteId, Collection<CrawlStatus> statuses);

    @Modifying
    @Transactional
    @Query("update CrawlJob c set c.pagesCrawled = :pages where c.id = :id")
    void updateProgress(UUID id, int pages);
}
