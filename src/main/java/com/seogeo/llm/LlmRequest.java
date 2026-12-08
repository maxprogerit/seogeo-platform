package com.seogeo.llm;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One LLM call. Two shapes:
 * <ul>
 *   <li>{@link #structured}: answer must be JSON matching {@code jsonSchema} (strict mode);</li>
 *   <li>{@link #text}: free text, no system prompt, as a consumer would ask an assistant.</li>
 * </ul>
 *
 * @param purpose       what the call is for, e.g. "brand_profile"; used in cost reports
 * @param promptVersion e.g. "brand-profile/v1"; stored with every call and result
 * @param system        system prompt, or null for none
 * @param model         model override, or null for the configured default
 */
public record LlmRequest(
        UUID tenantId,
        String purpose,
        String promptVersion,
        String system,
        List<Message> messages,
        String schemaName,
        Map<String, Object> jsonSchema,
        String model) {

    public static LlmRequest structured(UUID tenantId, String purpose, String promptVersion, String system,
                                        List<Message> messages, String schemaName, Map<String, Object> jsonSchema) {
        return new LlmRequest(tenantId, purpose, promptVersion, system, messages, schemaName, jsonSchema, null);
    }

    public static LlmRequest text(UUID tenantId, String purpose, String model, String userMessage) {
        return new LlmRequest(tenantId, purpose, null, null, List.of(Message.user(userMessage)), null, null, model);
    }

    public boolean isStructured() {
        return jsonSchema != null;
    }

    public record Message(String role, String content) {
        public static Message user(String content) {
            return new Message("user", content);
        }

        public static Message assistant(String content) {
            return new Message("assistant", content);
        }
    }
}
