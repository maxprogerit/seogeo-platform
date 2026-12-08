package com.seogeo.crawl;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure function: HTML document -> on-page SEO facts. */
final class PageAnalyzer {

    // Heuristic: picks "@type": "X" and "@type": ["X", "Y"] without full JSON-LD expansion.
    private static final Pattern TYPE_FIELD = Pattern.compile("\"@type\"\\s*:\\s*(\"[^\"]+\"|\\[[^\\]]*\\])");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");

    static final int MAX_CONTENT_CHARS = 20_000;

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
        Set<String> outlinks = new LinkedHashSet<>();
        for (Element a : doc.select("a[href]")) {
            URI target = UrlUtils.parseHttp(a.absUrl("href"));
            if (target == null) {
                continue;
            }
            if (UrlUtils.sameSite(siteHost, target.getHost())) {
                internal++;
                boolean nofollow = a.attr("rel").toLowerCase(Locale.ROOT).contains("nofollow");
                if (!nofollow && !UrlUtils.looksLikeAsset(target)) {
                    outlinks.add(UrlUtils.normalize(target));
                }
            } else {
                external++;
            }
        }

        Elements images = doc.select("img");
        int missingAlt = (int) images.stream().filter(img -> !img.hasAttr("alt")).count();

        Elements jsonLd = doc.select("script[type=application/ld+json]");
        Set<String> schemaTypes = new LinkedHashSet<>();
        for (Element script : jsonLd) {
            Matcher m = TYPE_FIELD.matcher(script.data());
            while (m.find()) {
                Matcher q = QUOTED.matcher(m.group(1));
                while (q.find()) {
                    schemaTypes.add(q.group(1));
                }
            }
        }

        String text = doc.body() == null ? "" : doc.body().text();
        int words = text.isBlank() ? 0 : text.trim().split("\\s+").length;
        Element html = doc.selectFirst("html");

        return new PageSnapshot(url, depth, status, contentType, responseMs,
                emptyToNull(doc.title()),
                attr(doc, "meta[name=description]", "content"),
                h1s.isEmpty() ? null : h1s.first().text(),
                h1s.size(),
                doc.select("h2").size(),
                canonical,
                metaRobots,
                status == 200 && !noindex(metaRobots) && !noindex(xRobotsTag),
                words, internal, external,
                !jsonLd.isEmpty(),
                new ArrayList<>(schemaTypes),
                html == null ? null : emptyToNull(html.attr("lang")),
                doc.selectFirst("meta[name=viewport]") != null,
                images.size(),
                missingAlt,
                mainText(doc),
                List.copyOf(outlinks));
    }

    /** Body text with page chrome removed: what an LLM should read about the business. */
    static String mainText(Document doc) {
        if (doc.body() == null) {
            return null;
        }
        Element body = doc.body().clone();
        body.select("script, style, noscript, template, svg, iframe, nav, header, footer, form, "
                + "[role=navigation], [aria-hidden=true], .cookie, #cookie-banner").remove();
        Element main = body.selectFirst("main, [role=main], article");
        String text = (main != null ? main : body).text().trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() > MAX_CONTENT_CHARS ? text.substring(0, MAX_CONTENT_CHARS) : text;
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
