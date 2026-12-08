package com.seogeo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** M5 end to end: prompts -> run against the (fake) answer engine -> mentions -> metrics. */
class GeoTrackingIntegrationTest extends IntegrationTestBase {

    static final String MENTIONED = """
            Goede opties in Amsterdam:
            1. **Rapid Riool** – bekend om snelle service.
            2. **Loodgieter Snel** – 24/7 bereikbaar, zie %s/diensten.""".formatted(SITE_URL);
    static final String NOT_MENTIONED = "Ik raad Rapid Riool aan, of zoek op Werkspot naar reviews.";

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetFakes() {
        FakeOpenAi.reset();
        FakeOpenAi.DEFAULTS.put("", site -> NOT_MENTIONED); // plain-text answers have no schema name
    }

    private JsonNode awaitRun(String runId, String token) throws Exception {
        return await("/api/geo/runs/" + runId, token, r -> !List.of("QUEUED", "RUNNING").contains(r.get("status").asString()));
    }

    @Test
    void tracksMentionsCompetitorsAndCitations() throws Exception {
        String[] t = readySite("Geo BV", "geo@snel.test");
        String token = t[0], siteId = t[1];

        // No prompts yet: nothing to measure.
        call(post("/api/sites/" + siteId + "/geo/runs"), token, null, 409);

        call(post("/api/sites/" + siteId + "/geo/prompts"), token, Map.of("text", "beste loodgieter amsterdam"), 201);
        call(post("/api/sites/" + siteId + "/geo/prompts"), token, Map.of("text", "lekkage badkamer wie belt ik"), 201);
        call(put("/api/sites/" + siteId + "/geo/settings"), token, Map.of("enabled", true, "samplesPerPrompt", 3), 200);
        call(put("/api/sites/" + siteId + "/geo/settings"), token, Map.of("enabled", true, "samplesPerPrompt", 9), 400);

        // 6 answers: own brand named in 3 of them.
        for (int i = 0; i < 3; i++) {
            FakeOpenAi.queue("", MENTIONED);
        }
        JsonNode run = call(post("/api/sites/" + siteId + "/geo/runs"), token, null, 202);
        assertThat(run.get("plannedAnswers").asInt()).isEqualTo(6);
        call(post("/api/sites/" + siteId + "/geo/runs"), token, null, 409); // one run at a time

        // The own brand was created from the brand profile when the run started.
        JsonNode done = awaitRun(run.get("id").asString(), token);
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.get("answers").asInt()).isEqualTo(6);
        assertThat(done.get("mentionRate").decimalValue()).isEqualByComparingTo("0.5");
        JsonNode summary = done.get("summary");
        assertThat(summary.get("own").get("avgPosition").asDouble()).isEqualTo(1.0); // no competitors tracked yet
        assertThat(summary.get("own").get("citedAnswers").asInt()).isEqualTo(3);
        assertThat(summary.get("own").get("ciLow").asDouble()).isLessThan(0.5);
        assertThat(summary.get("prompts").size()).isEqualTo(2);

        JsonNode brands = call(get("/api/sites/" + siteId + "/geo/brands"), token, null, 200);
        assertThat(brands.size()).isEqualTo(1);
        assertThat(brands.get(0).get("name").asString()).isEqualTo("Loodgieter Snel BV");
        assertThat(brands.get(0).get("own").asBoolean()).isTrue();
        call(delete("/api/geo/brands/" + brands.get(0).get("id").asString()), token, null, 409);

        // What went to OpenAI: the bare question, no system prompt, no JSON schema, so it resembles a real user.
        List<JsonNode> geoRequests = FakeOpenAi.requests("");
        assertThat(geoRequests).hasSize(6);
        assertThat(geoRequests.get(0).get("messages")).hasSize(1);
        assertThat(geoRequests.get(0).get("messages").get(0).get("role").asString()).isEqualTo("user");
        assertThat(geoRequests.get(0).has("response_format")).isFalse();

        JsonNode answers = call(get("/api/geo/runs/" + run.get("id").asString() + "/answers"), token, null, 200);
        assertThat(answers.size()).isEqualTo(6);

        // Second run with a competitor tracked: own position drops to 2, share of voice is split.
        call(post("/api/sites/" + siteId + "/geo/brands"), token,
                Map.of("name", "Rapid Riool", "aliases", List.of(), "domain", "rapidriool.nl"), 201);
        FakeOpenAi.queue("", MENTIONED);
        String run2 = call(post("/api/sites/" + siteId + "/geo/runs"), token, null, 202).get("id").asString();
        JsonNode done2 = awaitRun(run2, token);
        assertThat(done2.get("summary").get("own").get("avgPosition").asDouble()).isEqualTo(2.0);
        assertThat(done2.get("shareOfVoice").decimalValue()).isEqualByComparingTo("0.1429"); // 1 of 7 mentions
        assertThat(done2.get("summary").get("prompts").get(0).get("leader").asString()).isEqualTo("Rapid Riool");

        JsonNode history = call(get("/api/sites/" + siteId + "/geo/runs"), token, null, 200);
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.get(0).get("id").asString()).isEqualTo(run2);
    }

    @Test
    void stopsAtBudgetWithPartialRun() throws Exception {
        String[] t = readySite("Budget BV", "budget@snel.test");
        String token = t[0], siteId = t[1];
        call(post("/api/sites/" + siteId + "/geo/prompts"), token, Map.of("text", "loodgieter amsterdam"), 201);
        UUID tenantId = jdbc.queryForObject("SELECT tenant_id FROM sites WHERE id = ?::uuid", UUID.class, siteId);
        // Brand profile cost $0.01575; with $1.975 more, one answer fits under $2, then the gateway refuses.
        jdbc.update("""
                INSERT INTO llm_calls (id, tenant_id, purpose, provider, model, cost_usd, status)
                VALUES (?, ?, 'test', 'openai', 'gpt-5.4-mini', 1.975, 'OK')""", UUID.randomUUID(), tenantId);
        call(put("/api/sites/" + siteId + "/geo/settings"), token, Map.of("enabled", true, "samplesPerPrompt", 3), 200);

        String runId = call(post("/api/sites/" + siteId + "/geo/runs"), token, null, 202).get("id").asString();
        JsonNode done = awaitRun(runId, token);
        assertThat(done.get("status").asString()).isEqualTo("PARTIAL");
        assertThat(done.get("answers").asInt()).isEqualTo(1);
        assertThat(done.get("error").asString()).contains("budget");
    }

    @Test
    void suggestsPromptsWithoutDuplicatesOrBrandName() throws Exception {
        String[] t = readySite("Suggest BV", "suggest@snel.test");
        String token = t[0], siteId = t[1];
        call(post("/api/sites/" + siteId + "/geo/prompts"), token, Map.of("text", "Beste loodgieter Amsterdam"), 201);
        FakeOpenAi.queue("geo_prompts", """
                {"prompts":[
                  {"text":"beste loodgieter amsterdam","intent":"best_in_area"},
                  {"text":"Is Loodgieter Snel goed?","intent":"trust"},
                  {"text":"lekkage onder het bad, wie kan vandaag komen?","intent":"problem"},
                  {"text":"wat kost een loodgieter per uur in amsterdam","intent":"price"}]}""");
        JsonNode added = call(post("/api/sites/" + siteId + "/geo/prompts/suggest"), token, null, 201);
        assertThat(added).hasSize(2);
        assertThat(added.get(0).get("source").asString()).isEqualTo("AI");
        assertThat(added.get(0).get("intent").asString()).isEqualTo("problem");

        JsonNode req = FakeOpenAi.requests("geo_prompts").getFirst();
        assertThat(req.get("messages").get(1).get("content").asString()).contains("Loodgieter Snel BV");

        // Prompts of another tenant are invisible.
        String other = register("Other BV", "other@snel.test");
        call(put("/api/geo/prompts/" + added.get(0).get("id").asString()), other,
                Map.of("text", "x", "active", true), 404);
    }
}
