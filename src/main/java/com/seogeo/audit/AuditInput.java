package com.seogeo.audit;

import java.util.List;
import java.util.Set;

/** Everything the engine needs; no database or network access inside the engine. */
public record AuditInput(String siteUrl, List<AuditPage> pages, SiteResources resources, boolean crawlCapped) {

    public record AuditPage(String url, int depth, Integer statusCode, String contentType, Integer responseMs,
                            String title, String metaDescription, Integer h1Count, String canonical,
                            Boolean indexable, Integer wordCount, List<String> schemaTypes, String htmlLang,
                            Boolean hasViewport, Integer imagesMissingAlt, List<String> outlinks) {

        boolean isHtml() {
            return contentType != null && contentType.contains("html");
        }

        boolean isOkHtml() {
            return statusCode != null && statusCode == 200 && isHtml();
        }
    }

    /**
     * @param robotsTxt   body of robots.txt, or null if missing
     * @param sitemapUrls normalized URLs from the sitemap(s), or null if no sitemap was found
     * @param hasLlmsTxt  whether /llms.txt returned 200
     */
    public record SiteResources(String robotsTxt, Set<String> sitemapUrls, boolean hasLlmsTxt) {
    }
}
