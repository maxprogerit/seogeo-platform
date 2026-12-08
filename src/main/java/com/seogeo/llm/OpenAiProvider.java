package com.seogeo.llm;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI Chat Completions with Structured Outputs ({@code response_format: json_schema, strict: true}).
 * The base URL is configurable so tests run against a local mock server.
 */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(value = "app.llm.provider", havingValue = "openai", matchIfMissing = true)
public class OpenAiProvider implements LlmProvider {

    private final RestClient http;
    private final JsonMapper json;
    private final LlmProperties props;

    public OpenAiProvider(JsonMapper json, LlmProperties props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.timeout());
        factory.setReadTimeout(props.timeout());
        RestClient.Builder b = RestClient.builder().baseUrl(props.baseUrl()).requestFactory(factory);
        if (props.apiKey() != null && !props.apiKey().isBlank()) {
            b.defaultHeader("Authorization", "Bearer " + props.apiKey());
        }
        this.http = b.build();
        this.json = json;
        this.props = props;
    }

    @Override
    public String name() {
        return "openai";
    }

    @Override
    public LlmResponse complete(LlmRequest req) {
        List<Map<String, String>> messages = new ArrayList<>();
        if (req.system() != null) {
            messages.add(Map.of("role", "system", "content", req.system()));
        }
        req.messages().forEach(m -> messages.add(Map.of("role", m.role(), "content", m.content())));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", req.model() != null ? req.model() : props.model());
        body.put("messages", messages);
        body.put("max_completion_tokens", props.maxOutputTokens());
        if (req.isStructured()) {
            body.put("response_format", Map.of(
                    "type", "json_schema",
                    "json_schema", Map.of("name", req.schemaName(), "strict", true, "schema", req.jsonSchema())));
        }

        long started = System.currentTimeMillis();
        byte[] bytes;
        try {
            bytes = http.post().uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body))
                    .retrieve()
                    .body(byte[].class); // bytes: a proxy or gateway sometimes labels JSON application/octet-stream
        } catch (RestClientResponseException e) {
            HttpStatusCode code = e.getStatusCode();
            boolean retryable = code.value() == 429 || code.is5xxServerError();
            throw new LlmException("OpenAI HTTP " + code.value() + ": " + abbreviate(e.getResponseBodyAsString()),
                    retryable, e);
        } catch (ResourceAccessException e) {
            throw new LlmException("OpenAI unreachable: " + e.getMessage(), true, e);
        } catch (org.springframework.web.client.RestClientException e) {
            throw new LlmException("OpenAI response unreadable: " + e.getMessage(), true, e);
        }
        if (bytes == null || bytes.length == 0) {
            throw new LlmException("OpenAI returned an empty body", true, null);
        }
        String raw = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        long latency = System.currentTimeMillis() - started;
        return parse(raw, latency, req.isStructured());
    }

    LlmResponse parse(String raw, long latencyMs) {
        return parse(raw, latencyMs, true);
    }

    /** A cut-off JSON answer is useless; a cut-off text answer is still a valid sample. */
    LlmResponse parse(String raw, long latencyMs, boolean structured) {
        JsonNode root = json.readTree(raw);
        JsonNode choice = root.path("choices").path(0);
        JsonNode message = choice.path("message");
        String finish = choice.path("finish_reason").asString("");
        int in = root.path("usage").path("prompt_tokens").asInt(0);
        int out = root.path("usage").path("completion_tokens").asInt(0);
        String model = root.path("model").asString(props.model());

        if (message.hasNonNull("refusal")) {
            throw new LlmException("Model refused: " + message.get("refusal").asString(), false);
        }
        if (finish.equals("length") && structured) {
            throw new LlmException("Answer truncated at max_completion_tokens=" + props.maxOutputTokens(), false);
        }
        String content = message.path("content").asString(null);
        if (content == null || content.isBlank()) {
            throw new LlmException("Empty answer (finish_reason=" + finish + ")", true);
        }
        return new LlmResponse(content, model, in, out, null, latencyMs);
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 500 ? s.substring(0, 500) + "..." : s;
    }
}
