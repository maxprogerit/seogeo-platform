package com.seogeo.crawl;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.UUID;

public final class CrawlDtos {

    private CrawlDtos() {
    }

    public record StartCrawlRequest(@Min(1) @Max(500) Integer maxPages) {
    }

    public record CrawlResponse(UUID id, UUID siteId, CrawlStatus status, int maxPages, int pagesCrawled,
                                String error, Instant createdAt, Instant startedAt, Instant finishedAt) {
        static CrawlResponse from(CrawlJob c) {
            return new CrawlResponse(c.getId(), c.getSiteId(), c.getStatus(), c.getMaxPages(),
                    c.getPagesCrawled(), c.getError(), c.getCreatedAt(), c.getStartedAt(), c.getFinishedAt());
        }
    }

    public record PageResponse(UUID id, String url, int depth, Integer statusCode, String title,
                               String metaDescription, String h1, Integer h1Count, String canonical,
                               Boolean indexable, Integer wordCount, Integer internalLinks,
                               Integer externalLinks, Boolean hasJsonLd, Integer responseMs) {
        static PageResponse from(Page p) {
            return new PageResponse(p.getId(), p.getUrl(), p.getDepth(), p.getStatusCode(), p.getTitle(),
                    p.getMetaDescription(), p.getH1(), p.getH1Count(), p.getCanonical(), p.getIndexable(),
                    p.getWordCount(), p.getInternalLinks(), p.getExternalLinks(), p.getHasJsonLd(),
                    p.getResponseMs());
        }
    }
}
