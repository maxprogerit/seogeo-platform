package com.seogeo.crawl;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.crawler")
public record CrawlerProperties(String userAgent, Duration timeout, Duration delayBetweenRequests,
                                int defaultMaxPages, int hardMaxPages, boolean allowPrivateHosts) {
}
