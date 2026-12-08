package com.seogeo.brand;

import com.seogeo.llm.LlmGateway;
import com.seogeo.llm.LlmResponse;
import com.seogeo.llm.PromptTemplates;
import com.seogeo.llm.StructuredRequest;
import com.seogeo.llm.StructuredRequest.Message;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Extract -> validate -> (one repair round) -> strip what still cannot be verified.
 * Each round is one LLM call, so the worst case costs two calls.
 */
@Component
public class BrandProfileGenerator {

    public static final String PROMPT_VERSION = "brand-profile/v1";
    static final String PURPOSE = "brand_profile";

    public record Result(BrandProfileData profile, List<String> warnings, String model, int llmCalls) {
    }

    private final LlmGateway llm;
    private final PromptTemplates prompts;
    private final GroundingValidator validator;
    private final JsonMapper json;
    private final Map<String, Object> schema;

    @SuppressWarnings("unchecked")
    public BrandProfileGenerator(LlmGateway llm, PromptTemplates prompts, GroundingValidator validator,
                                 JsonMapper json) {
        this.llm = llm;
        this.prompts = prompts;
        this.validator = validator;
        this.json = json;
        try {
            this.schema = json.readValue(new ClassPathResource("schemas/brand-profile.json").getInputStream(),
                    Map.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Result generate(UUID tenantId, List<SourcePage> pages, String languageHint) {
        if (pages.isEmpty()) {
            throw new IllegalArgumentException("No pages with enough text to build a brand profile");
        }
        String system = prompts.render(PROMPT_VERSION,
                Map.of("language_hint", languageHint == null ? "the language of the pages" : languageHint));
        List<Message> messages = new ArrayList<>();
        messages.add(Message.user(renderPages(pages)));

        LlmResponse first = call(tenantId, system, messages);
        Parsed attempt = parse(first.json(), pages);
        if (attempt.problems().isEmpty()) {
            return new Result(attempt.profile(), List.of(), first.model(), 1);
        }

        messages.add(Message.assistant(first.json()));
        messages.add(Message.user("Your answer has these problems:\n- " + String.join("\n- ", attempt.problems())
                + "\nReturn the full corrected profile. Remove anything you cannot support with the pages."));
        LlmResponse second = call(tenantId, system, messages);
        Parsed repaired = parse(second.json(), pages);
        if (repaired.profile() == null) {
            throw new IllegalStateException("Model returned invalid JSON twice: " + repaired.problems());
        }
        if (repaired.problems().isEmpty()) {
            return new Result(repaired.profile(), List.of(), second.model(), 2);
        }
        List<String> warnings = repaired.problems().stream().map(p -> "Removed after validation: " + p).toList();
        return new Result(validator.stripUngrounded(repaired.profile(), pages), warnings, second.model(), 2);
    }

    private LlmResponse call(UUID tenantId, String system, List<Message> messages) {
        return llm.complete(new StructuredRequest(tenantId, PURPOSE, PROMPT_VERSION, system, List.copyOf(messages),
                "brand_profile", schema));
    }

    private record Parsed(BrandProfileData profile, List<String> problems) {
    }

    private Parsed parse(String raw, List<SourcePage> pages) {
        BrandProfileData data;
        try {
            data = json.readValue(raw, BrandProfileData.class);
        } catch (JacksonException e) {
            return new Parsed(null, List.of("answer is not valid JSON for the schema: " + e.getOriginalMessage()));
        }
        return new Parsed(data, validator.problems(data, pages));
    }

    /** Pages wrapped in tags; a closing tag inside page text is defused so it cannot break the frame. */
    static String renderPages(List<SourcePage> pages) {
        StringBuilder sb = new StringBuilder("Website pages:\n\n");
        for (SourcePage p : pages) {
            sb.append("<page url=\"").append(p.url()).append("\" title=\"")
                    .append(p.title() == null ? "" : p.title().replace("\"", "'")).append("\">\n")
                    .append(p.text().replace("</page", "</ page"))
                    .append("\n</page>\n\n");
        }
        return sb.toString();
    }
}
