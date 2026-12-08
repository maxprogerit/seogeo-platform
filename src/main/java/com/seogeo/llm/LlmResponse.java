package com.seogeo.llm;

import java.math.BigDecimal;

/** Raw structured answer plus usage; costUsd is null when the model has no configured price. */
public record LlmResponse(String json, String model, int inputTokens, int outputTokens, BigDecimal costUsd,
                          long latencyMs) {
}
