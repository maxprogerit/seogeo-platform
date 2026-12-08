package com.seogeo.crawl;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.crawler")
public record CrawlerProperties(String userAgent, Duration timeout, Duration delayBetweenRequests,
                                int defaultMaxPages, int hardMaxPages, boolean allowPrivateHosts,
                                /* Private hosts allowed even when allowPrivateHosts is false, e.g. the demo site. */
                                java.util.List<String> allowedPrivateHosts) {

    public CrawlerProperties {
        allowedPrivateHosts = allowedPrivateHosts == null ? java.util.List.of()
                : allowedPrivateHosts.stream().map(h -> h.trim().toLowerCase(java.util.Locale.ROOT)).toList();
    }
}
