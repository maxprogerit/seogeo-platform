package com.seogeo.crawl;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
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

    private static final int MAX_BODY_BYTES = 5 * 1024 * 1024;

    private final CrawlerProperties props;
    private final HostGuard guard;

    public Crawler(CrawlerProperties props) {
        this.props = props;
        this.guard = new HostGuard(props.allowPrivateHosts());
    }

    private record Target(String url, int depth) {
    }

    /** Crawls up to maxPages pages from the site root, emitting each result to sink. Returns pages emitted. */
    public int crawl(URI root, int maxPages, Consumer<PageSnapshot> sink) throws InterruptedException {
        guard.check(root);
        String siteHost = root.getHost();
        RobotsRules robots = loadRobots(root);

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

            for (String link : snap.discoveredInternalUrls()) {
                URI u = UrlUtils.parseHttp(link);
                if (u == null || !UrlUtils.sameSite(siteHost, u.getHost()) || UrlUtils.looksLikeAsset(u)) {
                    continue;
                }
                String norm = UrlUtils.normalize(u);
                if (seen.add(norm)) {
                    frontier.add(new Target(norm, t.depth() + 1));
                }
            }
            Thread.sleep(props.delayBetweenRequests());
        }
        return emitted;
    }

    private PageSnapshot fetch(URI uri, int depth, String siteHost) {
        long started = System.nanoTime();
        try {
            guard.check(uri);
            Connection.Response res = connect(uri.toString()).execute();
            int ms = (int) ((System.nanoTime() - started) / 1_000_000);
            int status = res.statusCode();
            String contentType = res.contentType();

            if (status >= 300 && status < 400 && res.hasHeader("Location")) {
                String location = uri.resolve(res.header("Location")).toString();
                return PageSnapshot.nonHtml(uri.toString(), depth, status, contentType, ms, List.of(location));
            }
            if (contentType != null && contentType.contains("html")) {
                return PageAnalyzer.analyze(res.parse(), uri.toString(), depth, status, contentType, ms,
                        res.header("X-Robots-Tag"), siteHost);
            }
            return PageSnapshot.nonHtml(uri.toString(), depth, status, contentType, ms, List.of());
        } catch (IOException | IllegalArgumentException e) {
            // Network error or blocked host: record the URL with no status so the audit can report it.
            return PageSnapshot.nonHtml(uri.toString(), depth, null, null, null, List.of());
        }
    }

    private RobotsRules loadRobots(URI root) {
        try {
            Connection.Response res = connect(root.resolve("/robots.txt").toString()).execute();
            return res.statusCode() == 200 ? RobotsRules.parse(res.body()) : RobotsRules.allowAll();
        } catch (IOException e) {
            return RobotsRules.allowAll();
        }
    }

    private Connection connect(String url) {
        return Jsoup.connect(url)
                .userAgent(props.userAgent())
                .timeout((int) props.timeout().toMillis())
                .followRedirects(false)
                .ignoreHttpErrors(true)
                .ignoreContentType(true)
                .maxBodySize(MAX_BODY_BYTES);
    }
}
