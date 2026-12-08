package com.seogeo.llm;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmGatewayTest {

    private final LlmProvider provider = mock(LlmProvider.class);
    private final LlmCallRepository calls = mock(LlmCallRepository.class);
    private final LlmProperties props = new LlmProperties("x", "k", "gpt-5.4-mini", Duration.ofSeconds(1), 100,
            new BigDecimal("1.00"), null, Map.of("gpt-5.4-mini",
            new LlmProperties.ModelPrice(new BigDecimal("0.75"), new BigDecimal("4.50"))));
    private final LlmGateway gateway = new LlmGateway(provider, calls, props);
    private final LlmRequest req = LlmRequest.structured(UUID.randomUUID(), "test", "t/v1", "sys",
            List.of(LlmRequest.Message.user("hi")), "s", Map.of());

    @Test
    void pricesDatedModelIdsByPrefixAndLogsTheCall() {
        when(calls.costSince(any(), any())).thenReturn(BigDecimal.ZERO);
        when(provider.name()).thenReturn("openai");
        when(provider.complete(req)).thenReturn(new LlmResponse("{}", "gpt-5.4-mini-2026-03-17",
                12_000, 1_500, null, 10));

        LlmResponse r = gateway.complete(req);

        // 12k * 0.75 / 1M + 1.5k * 4.50 / 1M
        assertThat(r.costUsd()).isEqualByComparingTo("0.015750");
        verify(calls).save(any(LlmCall.class));
    }

    @Test
    void stopsWhenDailyBudgetIsSpent() {
        when(calls.costSince(any(), any())).thenReturn(new BigDecimal("1.00"));
        assertThatThrownBy(() -> gateway.complete(req)).isInstanceOf(BudgetExceededException.class);
        verify(provider, never()).complete(any());
    }

    @Test
    void stopsWhenThePlatformWideBudgetIsSpent() {
        LlmProperties capped = new LlmProperties("x", "k", "gpt-5.4-mini", java.time.Duration.ofSeconds(1), 100,
                new BigDecimal("1.00"), new BigDecimal("5.00"), Map.of());
        LlmGateway g = new LlmGateway(provider, calls, capped);
        when(calls.costSince(any(), any())).thenReturn(BigDecimal.ZERO);
        when(calls.totalCostSince(any())).thenReturn(new BigDecimal("5.01"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> g.complete(req))
                .isInstanceOf(BudgetExceededException.class).hasMessageContaining("platform");
        org.mockito.Mockito.verifyNoInteractions(provider);
    }

    @Test
    void failedCallsAreLoggedToo() {
        when(calls.costSince(any(), any())).thenReturn(BigDecimal.ZERO);
        when(provider.name()).thenReturn("openai");
        when(provider.complete(req)).thenThrow(new LlmException("HTTP 429", true));
        assertThatThrownBy(() -> gateway.complete(req)).isInstanceOf(LlmException.class);
        verify(calls).save(any(LlmCall.class));
    }
}
