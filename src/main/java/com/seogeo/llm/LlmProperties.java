package com.seogeo.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

@ConfigurationProperties("app.llm")
public record LlmProperties(
        String baseUrl,
        String apiKey,
        String model,
        Duration timeout,
        int maxOutputTokens,
        /* Hard stop per tenant per UTC day; protects against runaway loops. */
        BigDecimal dailyBudgetUsdPerTenant,
        /* Optional cap on all tenants together; protects a public deployment from mass sign-ups. */
        BigDecimal globalDailyBudgetUsd,
        Map<String, ModelPrice> pricing) {

    public record ModelPrice(BigDecimal inputPerMillion, BigDecimal outputPerMillion) {
    }

    public LlmProperties {
        pricing = pricing == null ? Map.of() : pricing;
    }
}
