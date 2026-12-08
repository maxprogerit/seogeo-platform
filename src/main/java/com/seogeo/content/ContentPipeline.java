package com.seogeo.content;

import com.seogeo.brand.SourcePage;
import com.seogeo.llm.LlmGateway;
import com.seogeo.llm.LlmResponse;
import com.seogeo.llm.PromptTemplates;
import com.seogeo.llm.LlmRequest;
import com.seogeo.llm.LlmRequest.Message;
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
import java.util.stream.Collectors;

/**
 * draft -> sanitize -> SEO checklist -> AI editor review -> (one revision round) -> result.
 * Worst case four LLM calls per version; the result may still fail checks, in which case
 * the review policy keeps it away from automatic publishing.
 */
@Component
public class ContentPipeline {

    public static final String DRAFT_PROMPT = "content-draft/v1";
    public static final String REVIEW_PROMPT = "content-review/v1";

    public record Result(ContentDraft draft, QualityReport quality, String model, int llmCalls) {
    }

    private final LlmGateway llm;
    private final PromptTemplates prompts;
    private final JsonMapper json;
    private final Map<String, Object> draftSchema;
    private final Map<String, Object> reviewSchema;

    public ContentPipeline(LlmGateway llm, PromptTemplates prompts, JsonMapper json) {
        this.llm = llm;
        this.prompts = prompts;
        this.json = json;
        this.draftSchema = schema("schemas/content-draft.json");
        this.reviewSchema = schema("schemas/content-review.json");
    }

    public Result run(UUID tenantId, ContentContext ctx) {
        String system = prompts.render(DRAFT_PROMPT, Map.of(
                "min_words", String.valueOf(ctx.minWords() + 200),
                "max_words", String.valueOf(ctx.minWords() + 700)));
        List<Message> conversation = new ArrayList<>();
        conversation.add(Message.user(taskMessage(ctx)));

        LlmResponse first = draftCall(tenantId, system, conversation);
        Evaluated v1 = evaluate(tenantId, first.content(), ctx);
        int calls = 2;
        if (!v1.quality().needsRevision()) {
            return new Result(v1.draft(), v1.quality(), first.model(), calls);
        }

        conversation.add(Message.assistant(first.content()));
        // Models tend to shorten a page when asked to fix it, which then fails the word count: say so explicitly.
        conversation.add(Message.user("Revise the page. Fix every point below and return the complete page.\n- "
                + String.join("\n- ", v1.quality().problemsForRevision())
                + "\nKeep the body at least " + (ctx.minWords() + 200) + " words: rewrite the weak parts, do not just cut them."));
        LlmResponse second = draftCall(tenantId, system, conversation);
        Evaluated v2 = evaluate(tenantId, second.content(), ctx);
        calls += 2;
        // Keep the better of the two if the revision made things worse.
        Evaluated best = preferRevision(v1.quality(), v2.quality()) ? v2 : v1;
        return new Result(best.draft(), best.quality(), second.model(), calls);
    }

    /** A revision that breaks a required check loses to an original that passed them, whatever the score. */
    static boolean preferRevision(QualityReport original, QualityReport revision) {
        if (original.hardChecksPassed() != revision.hardChecksPassed()) {
            return revision.hardChecksPassed();
        }
        return revision.score() >= original.score();
    }

    /** Re-check a human-edited draft. No LLM calls: editor review is skipped for human text. */
    public QualityReport checkOnly(ContentDraft draft, ContentContext ctx) {
        boolean changed = HtmlSanitizer.wouldChange(draft.bodyHtml(), ctx.siteUrl());
        return QualityReport.of(SeoChecklist.run(normalize(draft, ctx), ctx, changed), null);
    }

    public ContentDraft normalize(ContentDraft d, ContentContext ctx) {
        return new ContentDraft(d.title().trim(), d.metaDescription().trim(), SeoChecklist.slugify(d.slug()),
                d.h1().trim(), HtmlSanitizer.clean(d.bodyHtml(), ctx.siteUrl()), d.faq());
    }

    private record Evaluated(ContentDraft draft, QualityReport quality) {
    }

    private Evaluated evaluate(UUID tenantId, String rawDraft, ContentContext ctx) {
        ContentDraft parsed;
        try {
            parsed = json.readValue(rawDraft, ContentDraft.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("Model returned a draft that does not match the schema: "
                    + e.getOriginalMessage());
        }
        boolean changed = HtmlSanitizer.wouldChange(parsed.bodyHtml(), ctx.siteUrl());
        ContentDraft draft = normalize(parsed, ctx);
        List<Check> checks = new ArrayList<>(SeoChecklist.run(draft, ctx, changed));
        ContentReview review = reviewCall(tenantId, draft, ctx);
        checks.add(Check.hard("NO_UNSUPPORTED_CLAIMS", review.unsupportedClaims().isEmpty(),
                "Remove claims the brand profile does not support: " + review.unsupportedClaims().stream()
                        .map(ContentReview.UnsupportedClaim::claim).collect(Collectors.joining("; "))));
        return new Evaluated(draft, QualityReport.of(checks, review));
    }

    private LlmResponse draftCall(UUID tenantId, String system, List<Message> conversation) {
        return llm.complete(LlmRequest.structured(tenantId, "content_draft", DRAFT_PROMPT, system,
                List.copyOf(conversation), "content_draft", draftSchema));
    }

    private ContentReview reviewCall(UUID tenantId, ContentDraft d, ContentContext ctx) {
        String message = "<brand_profile>\n" + json.writeValueAsString(ctx.brand()) + "\n</brand_profile>\n\n"
                + "<draft>\n" + json.writeValueAsString(d) + "\n</draft>";
        LlmResponse r = llm.complete(LlmRequest.structured(tenantId, "content_review", REVIEW_PROMPT,
                prompts.load(REVIEW_PROMPT), List.of(Message.user(message)), "content_review", reviewSchema));
        try {
            return json.readValue(r.content(), ContentReview.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("Model returned a review that does not match the schema");
        }
    }

    String taskMessage(ContentContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("<brand_profile>\n").append(json.writeValueAsString(ctx.brand())).append("\n</brand_profile>\n\n");
        sb.append("Task: ").append(ctx.type() == ContentType.NEW_PAGE
                ? "write a new page" : "rewrite and improve the existing page below").append('\n');
        sb.append("Target keyword: ").append(ctx.targetKeyword()).append('\n');
        if (!ctx.secondaryKeywords().isEmpty()) {
            sb.append("Secondary keywords: ").append(String.join(", ", ctx.secondaryKeywords())).append('\n');
        }
        if (ctx.brief() != null && !ctx.brief().isBlank()) {
            sb.append("Brief from the business: ").append(ctx.brief()).append('\n');
        }
        sb.append("\nInternal link candidates (use only these):\n");
        ctx.linkCandidates().forEach(l -> sb.append("- ").append(l.url())
                .append(l.title() == null ? "" : " (" + l.title() + ")").append('\n'));
        SourcePage existing = ctx.existingPage();
        if (existing != null) {
            sb.append("\n<existing_page url=\"").append(existing.url()).append("\">\n")
                    .append(existing.text().replace("</existing_page", "</ existing_page"))
                    .append("\n</existing_page>\n");
        }
        if (ctx.feedback() != null && !ctx.feedback().isBlank()) {
            sb.append("\n<reviewer_feedback>\n").append(ctx.feedback()).append("\n</reviewer_feedback>\n");
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> schema(String path) {
        try {
            return json.readValue(new ClassPathResource(path).getInputStream(), Map.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
