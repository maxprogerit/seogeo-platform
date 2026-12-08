package com.seogeo.llm;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiProviderTest {

    private final LlmProperties props = new LlmProperties("http://localhost:1", "test", "gpt-5.4-mini",
            Duration.ofSeconds(5), 1000, BigDecimal.ONE, null, Map.of());
    private final OpenAiProvider provider = new OpenAiProvider(JsonMapper.builder().build(), props);

    @Test
    void parsesContentAndUsage() {
        LlmResponse r = provider.parse("""
                {"model":"gpt-5.4-mini-2026-03-17","choices":[{"message":{"content":"{\\"a\\":1}","refusal":null},
                 "finish_reason":"stop"}],"usage":{"prompt_tokens":100,"completion_tokens":20}}""", 42);
        assertThat(r.content()).isEqualTo("{\"a\":1}");
        assertThat(r.model()).isEqualTo("gpt-5.4-mini-2026-03-17");
        assertThat(r.inputTokens()).isEqualTo(100);
        assertThat(r.outputTokens()).isEqualTo(20);
    }

    @Test
    void refusalIsPermanent() {
        assertThatThrownBy(() -> provider.parse("""
                {"choices":[{"message":{"content":null,"refusal":"I can't help with that"},"finish_reason":"stop"}]}
                """, 1)).isInstanceOfSatisfying(LlmException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void truncatedAnswerIsRejected() {
        assertThatThrownBy(() -> provider.parse("""
                {"choices":[{"message":{"content":"{\\"a\\":"},"finish_reason":"length"}]}""", 1))
                .hasMessageContaining("truncated");
    }
}
