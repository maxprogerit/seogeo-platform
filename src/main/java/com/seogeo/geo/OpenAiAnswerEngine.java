package com.seogeo.geo;

import com.seogeo.llm.LlmGateway;
import com.seogeo.llm.LlmRequest;
import com.seogeo.llm.LlmResponse;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Asks the prompt exactly as a user would: no system prompt, no hints about the customer.
 * Note: a plain API call answers from model knowledge; the ChatGPT app may also browse the web,
 * so these numbers approximate, not replicate, what app users see.
 */
@Component
public class OpenAiAnswerEngine implements AnswerEngine {

    public static final String NAME = "openai";

    private final LlmGateway llm;
    private final GeoProperties props;

    public OpenAiAnswerEngine(LlmGateway llm, GeoProperties props) {
        this.llm = llm;
        this.props = props;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String model() {
        return props.openaiModel();
    }

    @Override
    public LlmResponse ask(UUID tenantId, String prompt) {
        return llm.complete(LlmRequest.text(tenantId, "geo_tracking", props.openaiModel(), prompt));
    }
}
