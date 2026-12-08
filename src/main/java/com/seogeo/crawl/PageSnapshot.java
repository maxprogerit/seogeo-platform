package com.seogeo.crawl;

import java.util.List;

/** Immutable result of fetching and analysing one URL. Links are used for the crawl frontier only. */
public record PageSnapshot(
        String url, int depth, Integer statusCode, String contentType, Integer responseMs,
        String title, String metaDescription, String h1, Integer h1Count,
        String canonical, String metaRobots, Boolean indexable, Integer wordCount,
        Integer internalLinks, Integer externalLinks, Boolean hasJsonLd,
        List<String> discoveredInternalUrls) {

    static PageSnapshot nonHtml(String url, int depth, Integer status, String contentType, Integer ms,
                                List<String> discovered) {
        return new PageSnapshot(url, depth, status, contentType, ms, null, null, null, null,
                null, null, null, null, null, null, null, discovered);
    }
}
