package com.seogeo.geo;

import com.seogeo.llm.LlmResponse;

import java.util.UUID;

/** An AI assistant we measure visibility in. Add Claude, Gemini or Perplexity by adding a bean. */
public interface AnswerEngine {

    String name();

    String model();

    LlmResponse ask(UUID tenantId, String prompt);
}
