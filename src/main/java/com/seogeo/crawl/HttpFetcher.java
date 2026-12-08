package com.seogeo.crawl;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;

/**
 * The only way the app talks to customer websites: SSRF guard, bot User-Agent,
 * timeouts, body cap, no automatic redirects.
 */
@Component
public class HttpFetcher {

    private static final int MAX_BODY_BYTES = 5 * 1024 * 1024;

    private final CrawlerProperties props;
    private final HostGuard guard;

    public HttpFetcher(CrawlerProperties props) {
        this.props = props;
        this.guard = new HostGuard(props.allowPrivateHosts(), props.allowedPrivateHosts());
    }

    /** Throws IllegalArgumentException if the host is not allowed. */
    public void checkHost(URI uri) {
        guard.check(uri);
    }

    public Connection.Response get(URI uri) throws IOException {
        guard.check(uri);
        return Jsoup.connect(uri.toString())
                .userAgent(props.userAgent())
                .timeout((int) props.timeout().toMillis())
                .followRedirects(false)
                .ignoreHttpErrors(true)
                .ignoreContentType(true)
                .maxBodySize(MAX_BODY_BYTES)
                .execute();
    }

    /** Body of a 200 response, following up to 3 same-site redirects; empty on any other outcome. */
    public Optional<String> getText(URI uri) {
        URI current = uri;
        try {
            for (int hop = 0; hop < 4; hop++) {
                Connection.Response res = get(current);
                int code = res.statusCode();
                if (code == 200) {
                    return Optional.of(res.body());
                }
                if (code >= 300 && code < 400 && res.hasHeader("Location")) {
                    URI next = current.resolve(res.header("Location"));
                    if (!UrlUtils.sameSite(uri.getHost(), next.getHost())) {
                        return Optional.empty();
                    }
                    current = next;
                    continue;
                }
                return Optional.empty();
            }
        } catch (IOException | IllegalArgumentException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
