package com.seogeo.crawl;

import java.util.List;

/** Immutable result of fetching and analysing one URL. */
public record PageSnapshot(
        String url, int depth, Integer statusCode, String contentType, Integer responseMs,
        String title, String metaDescription, String h1, Integer h1Count, Integer h2Count,
        String canonical, String metaRobots, Boolean indexable, Integer wordCount,
        Integer internalLinks, Integer externalLinks, Boolean hasJsonLd, List<String> schemaTypes,
        String htmlLang, Boolean hasViewport, Integer imageCount, Integer imagesMissingAlt,
        /* Main text without navigation, header, footer and scripts; truncated. */
        String contentText,
        /* Normalized, de-duplicated internal URLs (followable links, or the redirect target). */
        List<String> outlinks) {

    static PageSnapshot nonHtml(String url, int depth, Integer status, String contentType, Integer ms,
                                List<String> outlinks) {
        return new PageSnapshot(url, depth, status, contentType, ms, null, null, null, null, null,
                null, null, null, null, null, null, null, List.of(), null, null, null, null, null, outlinks);
    }
}
