package com.seogeo.geo;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param openaiModel        model asked as "ChatGPT"; pick the one closest to what consumers use
 * @param maxActivePrompts   cap per site, keeps a run's cost bounded
 * @param maxSamples         cap on answers per prompt per engine
 * @param minDaysBetweenRuns scheduled runs skip sites tracked more recently than this
 * @param concurrency        answers requested in parallel per run; the budget check may let up to
 *                           concurrency - 1 extra calls through when the limit is hit
 */
@ConfigurationProperties("app.geo")
public record GeoProperties(String openaiModel, int maxActivePrompts, int maxSamples, int minDaysBetweenRuns, int concurrency) {

    public GeoProperties {
        concurrency = Math.max(1, concurrency);
    }
}
