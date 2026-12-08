package com.seogeo;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End to end: crawl, audit, brand profile, tenancy and auth. */
class PlatformFlowIntegrationTest extends IntegrationTestBase {

    @Test
    void crawlsSiteEndToEnd() throws Exception {
        String token = register("Acme BV", "owner@acme.test");
        String siteUrl = SITE_URL;

        JsonNode site = call(post("/api/sites"), token, Map.of("url", siteUrl), 201);
        String siteId = site.get("id").asString();

        JsonNode crawl = call(post("/api/sites/" + siteId + "/crawls"), token, Map.of("maxPages", 10), 202);
        assertThat(crawl.get("status").asString()).isEqualTo("QUEUED");
        String crawlId = crawl.get("id").asString();

        JsonNode done = awaitCrawl(crawlId, token);
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.get("pagesCrawled").asInt()).isEqualTo(3); // /admin is blocked by robots.txt

        JsonNode pages = call(get("/api/crawls/" + crawlId + "/pages"), token, null, 200);
        assertThat(pages.get("totalItems").asInt()).isEqualTo(3);
        JsonNode contact = null;
        for (JsonNode p : pages.get("items")) {
            if (p.get("url").asString().endsWith("/contact")) {
                contact = p;
            }
        }
        assertThat(contact).isNotNull();
        assertThat(contact.get("indexable").asBoolean()).isFalse();
        assertThat(contact.get("h1Count").asInt()).isZero();

        // Crawl completion queues the audit automatically.
        JsonNode report = awaitGet("/api/sites/" + siteId + "/audits/latest", token);
        assertThat(report.get("audit").get("pagesAnalyzed").asInt()).isEqualTo(3);
        assertThat(report.get("audit").get("score").asInt()).isBetween(1, 99);
        java.util.Set<String> codes = new java.util.HashSet<>();
        report.get("issues").forEach(i -> codes.add(i.get("code").asString()));
        assertThat(codes).contains("NO_HTTPS", "SITEMAP_MISSING", "LLMS_TXT_MISSING", "AI_CRAWLERS_BLOCKED",
                "H1_MISSING", "NOINDEX_PAGES");
        assertThat(report.get("issues").get(0).get("severity").asString()).isEqualTo("CRITICAL");
    }

    @Test
    void buildsBrandProfileWithRepairRoundAndTracksCost() throws Exception {
        FakeOpenAi.reset();
        String token = register("Snel BV", "owner@snel.test");
        String siteUrl = SITE_URL;
        String siteId = call(post("/api/sites"), token, Map.of("url", siteUrl), 201).get("id").asString();

        // No crawl yet -> clear error instead of an LLM call on nothing.
        call(post("/api/sites/" + siteId + "/brand-profile"), token, null, 409);

        String crawlId = call(post("/api/sites/" + siteId + "/crawls"), token, Map.of(), 202).get("id").asString();
        awaitCrawl(crawlId, token);

        // First answer cites a page that was never shown to the model; the second one is correct.
        FakeOpenAi.queue("brand_profile", profileJson(siteUrl + "/prijzen"));
        FakeOpenAi.queue("brand_profile", profileJson(siteUrl + "/diensten"));
        JsonNode queued = call(post("/api/sites/" + siteId + "/brand-profile"), token, null, 202);
        assertThat(queued.get("version").asInt()).isEqualTo(1);

        JsonNode profile = awaitGet("/api/sites/" + siteId + "/brand-profile", token);
        assertThat(profile.get("status").asString()).isEqualTo("READY");
        assertThat(profile.get("source").asString()).isEqualTo("AI");
        assertThat(profile.get("promptVersion").asString()).isEqualTo("brand-profile/v1");
        assertThat(profile.get("warnings").size()).isZero();
        assertThat(profile.get("profile").get("businessName").asString()).isEqualTo("Loodgieter Snel BV");
        assertThat(profile.get("profile").get("serviceArea").get("isLocalBusiness").asBoolean()).isTrue();

        // What we actually sent to OpenAI.
        assertThat(FakeOpenAi.REQUESTS).hasSize(2);
        assertThat(FakeOpenAi.AUTH_HEADERS).containsOnly("Bearer test-key");
        JsonNode first = FakeOpenAi.REQUESTS.get(0);
        assertThat(first.get("model").asString()).isEqualTo("gpt-5.4-mini");
        assertThat(first.get("response_format").get("json_schema").get("strict").asBoolean()).isTrue();
        String firstUser = first.get("messages").get(1).get("content").asString();
        assertThat(firstUser).contains("<page url=\"" + siteUrl + "/\"").contains("020-123 4567")
                .doesNotContain("<nav>");
        JsonNode second = FakeOpenAi.REQUESTS.get(1);
        assertThat(second.get("messages").get(3).get("content").asString())
                .contains("Your answer has these problems").contains("/prijzen");

        // Two calls of 12k in / 1.5k out at mini prices = 2 x $0.01575.
        JsonNode usage = call(get("/api/usage/llm"), token, null, 200);
        assertThat(usage.get("totalCostUsd").decimalValue()).isEqualByComparingTo("0.0315");
        assertThat(usage.get("lines").get(0).get("calls").asInt()).isEqualTo(2);

        // A user correction becomes version 2; history is kept.
        JsonNode edited = json.readTree(profileJson(siteUrl + "/diensten"));
        ((tools.jackson.databind.node.ObjectNode) edited).put("summary", "Handmatig aangepast");
        JsonNode v2 = call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/sites/" + siteId + "/brand-profile"), token, edited, 200);
        assertThat(v2.get("version").asInt()).isEqualTo(2);
        assertThat(v2.get("source").asString()).isEqualTo("USER");
        assertThat(call(get("/api/sites/" + siteId + "/brand-profile/versions"), token, null, 200).size())
                .isEqualTo(2);
    }

    @Test
    void tenantsCannotSeeEachOthersData() throws Exception {
        String tokenA = register("Tenant A", "a@tenant.test");
        String tokenB = register("Tenant B", "b@tenant.test");

        String siteId = call(post("/api/sites"), tokenA, Map.of("url", "https://example.nl"), 201)
                .get("id").asString();

        mvc.perform(get("/api/sites/" + siteId).header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        assertThat(call(get("/api/sites"), tokenB, null, 200).size()).isZero();
    }

    @Test
    void rejectsUnauthenticatedRequests() throws Exception {
        mvc.perform(get("/api/sites")).andExpect(status().isUnauthorized());
    }
}
