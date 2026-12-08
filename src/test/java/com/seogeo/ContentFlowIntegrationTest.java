package com.seogeo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** M4 end to end: generate -> check -> AI review -> revise -> human review -> publish to WordPress. */
class ContentFlowIntegrationTest extends IntegrationTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetFakes() {
        FakeOpenAi.reset();
        FakeWordPress.CREATED.clear();
    }

    private void connectWordPress(String token, String siteId) throws Exception {
        call(put("/api/sites/" + siteId + "/cms"), token, Map.of("baseUrl", FakeWordPress.URL,
                "username", FakeWordPress.USER, "applicationPassword", FakeWordPress.APP_PASSWORD), 200);
    }

    @Test
    void autopilotGeneratesChecksAndPublishesLive() throws Exception {
        String[] t = readySite("Auto BV", "auto@snel.test");
        String token = t[0], siteId = t[1];
        connectWordPress(token, siteId);
        call(put("/api/sites/" + siteId + "/settings"), token,
                Map.of("reviewMode", "AUTOPILOT", "spotCheckPercent", 0, "publishStatus", "LIVE"), 200);
        // The model slips in a script tag: it must never reach WordPress.
        FakeOpenAi.reset();
        FakeOpenAi.queue("content_draft", draftJson(SITE_URL, "<script>alert('x')</script>"));

        String id = call(post("/api/sites/" + siteId + "/content"), token, Map.of("type", "NEW_PAGE",
                "targetKeyword", "lekkage amsterdam", "secondaryKeywords", List.of("loodgieter")), 202)
                .get("id").asString();

        JsonNode done = await("/api/content/" + id, token, c -> c.get("status").asString().equals("PUBLISHED"));
        JsonNode current = done.get("current");
        assertThat(current.get("source").asString()).isEqualTo("AI");
        assertThat(current.get("hardChecksPassed").asBoolean()).isTrue();
        assertThat(current.get("llmCalls").asInt()).isEqualTo(2); // draft + review, no revision needed
        assertThat(current.get("draft").get("slug").asString()).isEqualTo("lekkage-amsterdam");
        assertThat(done.get("publishedUrl").asString()).isEqualTo("http://wp.test/lekkage-amsterdam/");

        // What WordPress received.
        assertThat(FakeWordPress.CREATED).hasSize(1);
        JsonNode wp = FakeWordPress.CREATED.getFirst();
        assertThat(wp.get("status").asString()).isEqualTo("publish");
        assertThat(wp.get("title").asString()).isEqualTo("Lekkage in Amsterdam verhelpen");
        assertThat(wp.get("content").asString()).doesNotContain("<script").contains("Veelgestelde vragen");
        JsonNode meta = wp.get("meta");
        assertThat(meta.get("seogeo_seo_title").asString()).isEqualTo("Lekkage in Amsterdam? Snel geholpen | Snel BV");
        JsonNode ld = json.readTree(meta.get("seogeo_json_ld").asString());
        List<String> types = ld.get("@graph").valueStream().map(n -> n.get("@type").asString()).toList();
        assertThat(types).containsExactly("LocalBusiness", "WebPage", "FAQPage");

        // The application password is stored encrypted and never returned.
        String stored = jdbc.queryForObject("select secret_encrypted from cms_connections where site_id = ?::uuid",
                String.class, siteId);
        assertThat(stored).startsWith("v1:").doesNotContain("abcd");
        assertThat(call(get("/api/sites/" + siteId + "/cms"), token, null, 200).toString()).doesNotContain("abcd");
    }

    @Test
    void failedChecksAreRevisedOnceThenWaitForHumanReview() throws Exception {
        String[] t = readySite("Review BV", "review@snel.test");
        String token = t[0], siteId = t[1];
        FakeOpenAi.reset();
        // Draft 1 links to a page that does not exist and the editor finds an invented claim.
        FakeOpenAi.queue("content_draft", draftJson(SITE_URL,
                "<p>Zie ook <a href=\"" + SITE_URL + "/prijzen\">prijzen</a>.</p>"));
        FakeOpenAi.queue("content_review", reviewJson(false));

        String id = call(post("/api/sites/" + siteId + "/content"), token,
                Map.of("type", "NEW_PAGE", "targetKeyword", "lekkage amsterdam"), 202).get("id").asString();
        JsonNode item = await("/api/content/" + id, token, c -> c.get("status").asString().equals("NEEDS_REVIEW"));

        // Four calls: draft, review, revised draft, review. The revision prompt names the exact problems.
        assertThat(FakeOpenAi.requests("content_draft")).hasSize(2);
        assertThat(FakeOpenAi.requests("content_review")).hasSize(2);
        String revisionAsk = FakeOpenAi.requests("content_draft").get(1).get("messages").get(3).get("content").asString();
        assertThat(revisionAsk).contains("pages that do not exist", "/prijzen", "Remove claims", "Gratis voorrijkosten",
                "Editor: 1. Remove free call-out claim.");
        assertThat(item.get("current").get("hardChecksPassed").asBoolean()).isTrue();
        assertThat(item.get("current").get("quality").get("review").get("verdict").asString()).isEqualTo("PASS");

        // Human asks for another version with specific feedback.
        FakeOpenAi.reset();
        call(post("/api/content/" + id + "/revise"), token, Map.of("instructions", "Maak het persoonlijker"), 202);
        item = await("/api/content/" + id, token, c -> c.get("status").asString().equals("NEEDS_REVIEW")
                && c.get("current").get("version").asInt() == 2);
        assertThat(FakeOpenAi.requests("content_draft").getFirst().get("messages").get(1).get("content").asString())
                .contains("<reviewer_feedback>\nMaak het persoonlijker");

        // Human edits the text directly: version 3, checked without any LLM call.
        FakeOpenAi.reset();
        JsonNode draft = item.get("current").get("draft");
        ((tools.jackson.databind.node.ObjectNode) draft).put("title", "Lekkage Amsterdam");
        item = call(put("/api/content/" + id), token, draft, 200);
        assertThat(item.get("current").get("version").asInt()).isEqualTo(3);
        assertThat(item.get("current").get("source").asString()).isEqualTo("USER");
        assertThat(item.get("current").get("quality").get("review").isNull()).isTrue();
        assertThat(FakeOpenAi.REQUESTS).isEmpty();
        assertThat(call(get("/api/content/" + id + "/versions"), token, null, 200).size()).isEqualTo(3);

        // Approve without a CMS: stays APPROVED, publishing explains what is missing.
        assertThat(call(post("/api/content/" + id + "/approve"), token, Map.of("note", "ok"), 200)
                .get("status").asString()).isEqualTo("APPROVED");
        call(post("/api/content/" + id + "/publish"), token, null, 409);

        // Connect WordPress and publish: default setting is DRAFT.
        connectWordPress(token, siteId);
        call(post("/api/content/" + id + "/publish"), token, null, 202);
        await("/api/content/" + id, token, c -> c.get("status").asString().equals("PUBLISHED"));
        assertThat(FakeWordPress.CREATED.getFirst().get("status").asString()).isEqualTo("draft");
    }

    @Test
    void rejectsWrongWordPressCredentialsAndContentWithoutBrandProfile() throws Exception {
        String token = register("Nope BV", "nope@snel.test");
        String siteId = call(post("/api/sites"), token, Map.of("url", SITE_URL), 201).get("id").asString();

        JsonNode error = call(put("/api/sites/" + siteId + "/cms"), token, Map.of("baseUrl", FakeWordPress.URL,
                "username", FakeWordPress.USER, "applicationPassword", "wrong"), 400);
        assertThat(error.get("detail").asString()).contains("rejected the credentials");

        call(post("/api/sites/" + siteId + "/content"), token,
                Map.of("type", "NEW_PAGE", "targetKeyword", "lekkage amsterdam"), 409);
    }
}
