package com.seogeo.crawl;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure function: HTML document -> on-page SEO facts. Easy to unit test. */
final class PageAnalyzer {

    private PageAnalyzer() {
    }

    static PageSnapshot analyze(Document doc, String url, int depth, int status, String contentType,
                                int responseMs, String xRobotsTag, String siteHost) {
        Elements h1s = doc.select("h1");
        String metaRobots = attr(doc, "meta[name=robots]", "content");
        String canonical = doc.select("link[rel=canonical]").stream()
                .map(e -> e.absUrl("href")).filter(s -> !s.isBlank()).findFirst().orElse(null);

        int internal = 0;
        int external = 0;
        List<String> discovered = new ArrayList<>();
        for (Element a : doc.select("a[href]")) {
            String abs = a.absUrl("href");
            URI target = UrlUtils.parseHttp(abs);
            if (target == null) {
                continue;
            }
            if (UrlUtils.sameSite(siteHost, target.getHost())) {
                internal++;
                if (!a.attr("rel").toLowerCase(Locale.ROOT).contains("nofollow")) {
                    discovered.add(abs);
                }
            } else {
                external++;
            }
        }

        String text = doc.body() == null ? "" : doc.body().text();
        int words = text.isBlank() ? 0 : text.trim().split("\\s+").length;

        return new PageSnapshot(url, depth, status, contentType, responseMs,
                emptyToNull(doc.title()),
                attr(doc, "meta[name=description]", "content"),
                h1s.isEmpty() ? null : h1s.first().text(),
                h1s.size(),
                canonical,
                metaRobots,
                status == 200 && !noindex(metaRobots) && !noindex(xRobotsTag),
                words, internal, external,
                !doc.select("script[type=application/ld+json]").isEmpty(),
                discovered);
    }

    private static boolean noindex(String directives) {
        return directives != null && directives.toLowerCase(Locale.ROOT).contains("noindex");
    }

    private static String attr(Document doc, String css, String attr) {
        Element e = doc.selectFirst(css);
        return e == null ? null : emptyToNull(e.attr(attr));
    }

    private static String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
