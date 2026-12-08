package com.seogeo;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** M6 read models: one call per dashboard screen. */
class DashboardIntegrationTest extends IntegrationTestBase {

    @Test
    void metaIsPublicAndSaysWhetherAiIsSimulated() throws Exception {
        mvc.perform(get("/api/meta")).andExpect(status().isOk())
                .andExpect(jsonPath("$.llmProvider").value("openai"))
                .andExpect(jsonPath("$.simulatedAi").value(false));
    }

    @Test
    void overviewAggregatesCrawlAuditProfileContentAndGeo() throws Exception {
        FakeOpenAi.reset();
        FakeOpenAi.DEFAULTS.put("", s -> "Try Loodgieter Snel or Rapid Riool.");
        String[] t = readySite("Dash BV", "dash@snel.test");
        String token = t[0], siteId = t[1];
        call(post("/api/sites/" + siteId + "/geo/prompts"), token, Map.of("text", "loodgieter amsterdam"), 201);
        String runId = call(post("/api/sites/" + siteId + "/geo/runs"), token, null, 202).get("id").asString();
        await("/api/geo/runs/" + runId, token, r -> r.get("status").asString().equals("COMPLETED"));
        await("/api/sites/" + siteId + "/audits/latest", token, r -> true);

        JsonNode o = call(get("/api/sites/" + siteId + "/overview"), token, null, 200);
        assertThat(o.get("lastCrawl").get("status").asString()).isEqualTo("COMPLETED");
        assertThat(o.get("audit").get("score").asInt()).isBetween(1, 99);
        assertThat(o.get("previousAudit").isNull()).isTrue();
        assertThat(o.get("brandProfileStatus").asString()).isEqualTo("READY");
        assertThat(o.get("activePrompts").asInt()).isEqualTo(1);
        assertThat(o.get("geoTrend")).hasSize(1);
        assertThat(o.get("geoTrend").get(0).get("mentionRate").decimalValue()).isEqualByComparingTo("1");

        JsonNode all = call(get("/api/dashboard"), token, null, 200);
        assertThat(all).hasSize(1);
        assertThat(all.get(0).get("id").asString()).isEqualTo(siteId);

        // Daily cost series is continuous and ends today.
        JsonNode daily = call(get("/api/usage/llm/daily?days=7"), token, null, 200);
        assertThat(daily.get("days")).hasSize(7);
        assertThat(daily.get("days").get(6).get("day").asString())
                .isEqualTo(LocalDate.now(ZoneOffset.UTC).toString());
        assertThat(daily.get("todayCostUsd").decimalValue()).isPositive();
        assertThat(daily.get("days").get(0).get("calls").asInt()).isZero();
    }
}
