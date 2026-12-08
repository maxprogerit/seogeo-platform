package com.seogeo.llm;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A request whose answer must be JSON matching {@code jsonSchema} (strict mode).
 *
 * @param purpose       what the call is for, e.g. "brand_profile"; used in cost reports
 * @param promptVersion e.g. "brand-profile/v1"; stored with every call and result
 * @param messages      conversation after the system prompt (user / assistant turns)
 */
public record StructuredRequest(
        UUID tenantId,
        String purpose,
        String promptVersion,
        String system,
        List<Message> messages,
        String schemaName,
        Map<String, Object> jsonSchema) {

    public record Message(String role, String content) {
        public static Message user(String content) {
            return new Message("user", content);
        }

        public static Message assistant(String content) {
            return new Message("assistant", content);
        }
    }
}
