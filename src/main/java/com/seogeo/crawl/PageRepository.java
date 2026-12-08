package com.seogeo.crawl;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.UUID;

public interface PageRepository extends JpaRepository<com.seogeo.crawl.Page, UUID> {

    Page<com.seogeo.crawl.Page> findAllByTenantIdAndCrawlJobIdOrderByDepthAscUrlAsc(
            UUID tenantId, UUID crawlJobId, Pageable pageable);

    java.util.List<com.seogeo.crawl.Page> findAllByCrawlJobId(UUID crawlJobId);

    @Modifying
    @Query("delete from Page p where p.crawlJobId = :crawlJobId")
    void deleteAllByCrawlJobId(UUID crawlJobId);
}
