package com.seogeo.llm;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prompts live in src/main/resources/prompts/{name}/{version}.md, reviewed and versioned like code.
 * The version id ("brand-profile/v1") is stored with each LLM call and each result it produced.
 */
@Component
public class PromptTemplates {

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String load(String versionId) {
        return cache.computeIfAbsent(versionId, id -> {
            try {
                return new ClassPathResource("prompts/" + id + ".md").getContentAsString(StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("Prompt not found: " + id, e);
            }
        });
    }

    public String render(String versionId, Map<String, String> vars) {
        String text = load(versionId);
        for (var e : vars.entrySet()) {
            text = text.replace("{{" + e.getKey() + "}}", e.getValue());
        }
        return text;
    }
}
