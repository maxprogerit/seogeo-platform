package com.seogeo.jobs;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("app.jobs")
public record JobProperties(boolean enabled, long pollIntervalMs, int batchSize, int maxConcurrency,
                            Duration staleAfter) {
}
