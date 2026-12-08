package com.seogeo.llm;

import java.math.BigDecimal;

/** Answer text (JSON for structured calls) plus usage; costUsd is null when the model has no configured price. */
public record LlmResponse(String content, String model, int inputTokens, int outputTokens, BigDecimal costUsd,
                          long latencyMs) {
}
