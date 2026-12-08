package com.seogeo.audit;

import com.seogeo.crawl.HttpFetcher;
import com.seogeo.crawl.RobotsRules;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/** Fetches site-wide files the audit checks: robots.txt, sitemap(s), llms.txt. */
@Component
public class SiteResourceLoader {

    static final int MAX_SITEMAP_URLS = 5000;
    static final int MAX_SITEMAP_FILES = 10;

    private final HttpFetcher http;

    public SiteResourceLoader(HttpFetcher http) {
        this.http = http;
    }

    public AuditInput.SiteResources load(URI root) {
        String robotsTxt = http.getText(root.resolve("/robots.txt")).orElse(null);
        Set<String> sitemapLocations = new LinkedHashSet<>();
        if (robotsTxt != null) {
            sitemapLocations.addAll(RobotsRules.parse(robotsTxt).sitemaps());
        }
        if (sitemapLocations.isEmpty()) {
            sitemapLocations.add(root.resolve("/sitemap.xml").toString());
        }
        Set<String> urls = loadSitemaps(sitemapLocations);
        boolean llms = http.getText(root.resolve("/llms.txt")).filter(s -> !s.isBlank()).isPresent();
        return new AuditInput.SiteResources(robotsTxt, urls, llms);
    }

    /** Follows sitemap indexes breadth-first. Returns null when no sitemap could be read. */
    private Set<String> loadSitemaps(Set<String> start) {
        Deque<String> queue = new ArrayDeque<>(start);
        Set<String> visited = new HashSet<>();
        Set<String> urls = new LinkedHashSet<>();
        boolean any = false;
        while (!queue.isEmpty() && visited.size() < MAX_SITEMAP_FILES && urls.size() < MAX_SITEMAP_URLS) {
            String loc = queue.poll();
            if (!visited.add(loc)) {
                continue;
            }
            URI uri;
            try {
                uri = URI.create(loc.trim());
            } catch (IllegalArgumentException e) {
                continue;
            }
            Optional<String> body = http.getText(uri);
            if (body.isEmpty() || !body.get().contains("<")) {
                continue;
            }
            Document xml = Jsoup.parse(body.get(), "", Parser.xmlParser());
            boolean isIndex = !xml.select("sitemapindex").isEmpty();
            if (!isIndex && xml.select("urlset").isEmpty()) {
                continue;
            }
            any = true;
            for (Element e : xml.select(isIndex ? "sitemap > loc" : "url > loc")) {
                if (isIndex) {
                    queue.add(e.text().trim());
                } else if (urls.size() < MAX_SITEMAP_URLS) {
                    urls.add(AuditEngine.norm(e.text().trim()));
                }
            }
        }
        return any ? urls : null;
    }
}
