package com.seogeo.llm;

/** One implementation per vendor. Callers never use this directly: go through {@link LlmGateway}. */
public interface LlmProvider {

    String name();

    /** Returns the JSON text of the answer and token usage. Cost is added by the gateway. */
    LlmResponse complete(StructuredRequest request);
}
