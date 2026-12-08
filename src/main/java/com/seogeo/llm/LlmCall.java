package com.seogeo.llm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Audit log of one LLM call. Append-only. */
@Entity
@Table(name = "llm_calls")
public class LlmCall {

    @Id
    private UUID id;
    @Column(name = "tenant_id")
    private UUID tenantId;
    @Column(nullable = false)
    private String purpose;
    @Column(nullable = false)
    private String provider;
    @Column(nullable = false)
    private String model;
    @Column(name = "prompt_version")
    private String promptVersion;
    @Column(name = "input_tokens")
    private Integer inputTokens;
    @Column(name = "output_tokens")
    private Integer outputTokens;
    @Column(name = "cost_usd")
    private BigDecimal costUsd;
    @Column(name = "latency_ms")
    private Integer latencyMs;
    @Column(nullable = false)
    private String status;
    private String error;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LlmCall() {
    }

    static LlmCall success(StructuredRequest req, String provider, LlmResponse r) {
        LlmCall c = base(req, provider, r.model(), "OK");
        c.inputTokens = r.inputTokens();
        c.outputTokens = r.outputTokens();
        c.costUsd = r.costUsd();
        c.latencyMs = (int) r.latencyMs();
        return c;
    }

    static LlmCall failure(StructuredRequest req, String provider, String model, String error) {
        LlmCall c = base(req, provider, model, "ERROR");
        c.error = error;
        return c;
    }

    private static LlmCall base(StructuredRequest req, String provider, String model, String status) {
        LlmCall c = new LlmCall();
        c.id = UUID.randomUUID();
        c.tenantId = req.tenantId();
        c.purpose = req.purpose();
        c.provider = provider;
        c.model = model;
        c.promptVersion = req.promptVersion();
        c.status = status;
        c.createdAt = Instant.now();
        return c;
    }
}
