package com.seogeo.crawl;

import org.jsoup.Connection;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Breadth-first, single-site, polite crawler. Stateless: one call = one crawl.
 * Redirects are followed manually so each hop goes through the SSRF guard and stays on-site.
 */
@Component
public class Crawler {

    private final CrawlerProperties props;
    private final HttpFetcher http;

    public Crawler(CrawlerProperties props, HttpFetcher http) {
        this.props = props;
        this.http = http;
    }

    private record Target(String url, int depth) {
    }

    /** Crawls up to maxPages pages from the site root, emitting each result to sink. Returns pages emitted. */
    public int crawl(URI root, int maxPages, Consumer<PageSnapshot> sink) throws InterruptedException {
        http.checkHost(root);
        String siteHost = root.getHost();
        RobotsRules robots = http.getText(root.resolve("/robots.txt"))
                .map(RobotsRules::parse).orElse(RobotsRules.allowAll());

        Deque<Target> frontier = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        String start = UrlUtils.normalize(root);
        frontier.add(new Target(start, 0));
        seen.add(start);

        int emitted = 0;
        while (!frontier.isEmpty() && emitted < maxPages) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Crawl interrupted");
            }
            Target t = frontier.poll();
            URI uri = URI.create(t.url());
            String pathAndQuery = uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            if (!robots.isAllowed(pathAndQuery)) {
                continue;
            }

            PageSnapshot snap = fetch(uri, t.depth(), siteHost);
            sink.accept(snap);
            emitted++;

            for (String link : snap.outlinks()) {
                URI u = UrlUtils.parseHttp(link);
                if (u != null && UrlUtils.sameSite(siteHost, u.getHost()) && !UrlUtils.looksLikeAsset(u)
                        && seen.add(link)) {
                    frontier.add(new Target(link, t.depth() + 1));
                }
            }
            Thread.sleep(props.delayBetweenRequests());
        }
        return emitted;
    }

    private PageSnapshot fetch(URI uri, int depth, String siteHost) {
        long started = System.nanoTime();
        try {
            Connection.Response res = http.get(uri);
            int ms = (int) ((System.nanoTime() - started) / 1_000_000);
            int status = res.statusCode();
            String contentType = res.contentType();

            if (status >= 300 && status < 400 && res.hasHeader("Location")) {
                URI target = UrlUtils.parseHttp(uri.resolve(res.header("Location")).toString());
                List<String> next = target == null ? List.of() : List.of(UrlUtils.normalize(target));
                return PageSnapshot.nonHtml(uri.toString(), depth, status, contentType, ms, next);
            }
            if (contentType != null && contentType.contains("html")) {
                return PageAnalyzer.analyze(res.parse(), uri.toString(), depth, status, contentType, ms,
                        res.header("X-Robots-Tag"), siteHost);
            }
            return PageSnapshot.nonHtml(uri.toString(), depth, status, contentType, ms, List.of());
        } catch (IOException | IllegalArgumentException e) {
            // Network error or blocked host: keep the URL with no status so the audit reports it.
            return PageSnapshot.nonHtml(uri.toString(), depth, null, null, null, List.of());
        }
    }
}
