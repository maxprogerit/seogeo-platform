package com.seogeo;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End to end: register -> add site -> crawl a local test site through the job queue -> read pages. */
@SpringBootTest(properties = {
        "app.crawler.allow-private-hosts=true",
        "app.crawler.delay-between-requests=0ms",
        "app.jobs.poll-interval-ms=200",
        // The container stops before the cached context closes; don't let the poller hang shutdown.
        "spring.datasource.hikari.connection-timeout=2000"
})
@AutoConfigureMockMvc
@Testcontainers
class PlatformFlowIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    static HttpServer testSite;

    /** Fake OpenAI: answers queued contents in order (default: a valid profile) and records requests. */
    static final HttpServer openAi;
    static final java.util.Deque<String> openAiContents = new java.util.concurrent.ConcurrentLinkedDeque<>();
    static final java.util.List<String> openAiRequests = new java.util.concurrent.CopyOnWriteArrayList<>();
    static final java.util.List<String> openAiAuthHeaders = new java.util.concurrent.CopyOnWriteArrayList<>();
    static volatile String siteUrlForMock = "";

    static {
        try {
            openAi = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        openAi.createContext("/v1/chat/completions", ex -> {
            openAiRequests.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            openAiAuthHeaders.add(ex.getRequestHeaders().getFirst("Authorization"));
            String content = openAiContents.poll();
            if (content == null) {
                content = profileJson(siteUrlForMock + "/diensten");
            }
            String body = JsonMapper.builder().build().writeValueAsString(Map.of(
                    "id", "chatcmpl-test", "model", "gpt-5.4-mini-2026-03-17",
                    "choices", java.util.List.of(Map.of("index", 0, "finish_reason", "stop",
                            "message", java.util.Map.of("role", "assistant", "content", content))),
                    "usage", Map.of("prompt_tokens", 12000, "completion_tokens", 1500)));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        openAi.start();
    }

    @org.springframework.test.context.DynamicPropertySource
    static void llmProps(org.springframework.test.context.DynamicPropertyRegistry r) {
        r.add("app.llm.base-url", () -> "http://127.0.0.1:" + openAi.getAddress().getPort() + "/v1");
        r.add("app.llm.api-key", () -> "test-key");
    }

    static String profileJson(String serviceUrl) {
        return """
                {"businessName":"Loodgieter Snel BV","summary":"Loodgieter in Amsterdam, 24/7 bij lekkage.",
                 "language":"nl",
                 "toneOfVoice":{"description":"Direct en persoonlijk","formality":"informal",
                                "addressesReaderAs":"informal_you","traits":["direct","behulpzaam"]},
                 "services":[{"name":"Lekkage verhelpen","description":"Binnen een uur ter plaatse",
                              "sourceUrl":"%s"}],
                 "targetAudiences":[{"name":"Huiseigenaren","needs":["snelle hulp bij lekkage"]}],
                 "usps":[{"claim":"2 jaar garantie op elke reparatie","sourceUrl":"%s"}],
                 "serviceArea":{"isLocalBusiness":true,"primaryLocation":"Amsterdam","areas":["Amsterdam"]},
                 "contact":{"phone":"020 1234567","email":"info@snel.test","address":null},
                 "competitorsMentioned":[],"missingInformation":["prijzen"]}""".formatted(serviceUrl, serviceUrl);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;

    @BeforeAll
    static void startTestSite() throws IOException {
        Map<String, String> pages = Map.of(
                "/", "<html><head><title>Home</title><meta name=description content='Welcome'></head>"
                        + "<body><nav><a href='/diensten'>Diensten</a><a href='/contact'>Contact</a>"
                        + "<a href='/admin'>Admin</a></nav><main><h1>Loodgieter Snel BV</h1>"
                        + "<p>Wij zijn jouw loodgieter in Amsterdam en omgeving. Binnen een uur bij je bij lekkage. "
                        + "Bel ons 24/7 op 020-123 4567 of mail info@snel.test. Al 15 jaar ervaring.</p></main>"
                        + "</body></html>",
                "/diensten", "<html><head><title>Diensten</title></head><body><h1>Diensten</h1>"
                        + "<p>Lekkage verhelpen, cv-ketel onderhoud en het ontstoppen van afvoeren. "
                        + "Wij werken met vaste prijzen en geven 2 jaar garantie op elke reparatie.</p>"
                        + "<a href='/'>Home</a></body></html>",
                "/contact", "<html><head><title>Contact</title><meta name=robots content=noindex></head>"
                        + "<body>No h1 here</body></html>",
                "/admin", "<html><body>secret</body></html>",
                "/robots.txt", "User-agent: *\nDisallow: /admin\n\nUser-agent: GPTBot\nDisallow: /\n");
        testSite = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        testSite.createContext("/", ex -> {
            String body = pages.get(ex.getRequestURI().getPath());
            int code = body == null ? 404 : 200;
            byte[] bytes = (body == null ? "not found" : body).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type",
                    ex.getRequestURI().getPath().endsWith(".txt") ? "text/plain" : "text/html; charset=utf-8");
            ex.sendResponseHeaders(code, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
        });
        testSite.start();
    }

    @AfterAll
    static void stopTestSite() {
        testSite.stop(0);
        openAi.stop(0);
    }

    @Test
    void crawlsSiteEndToEnd() throws Exception {
        String token = register("Acme BV", "owner@acme.test");
        String siteUrl = "http://127.0.0.1:" + testSite.getAddress().getPort();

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
        JsonNode report = awaitLatestAudit(siteId, token);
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
        openAiRequests.clear();
        openAiAuthHeaders.clear();
        openAiContents.clear();
        String token = register("Snel BV", "owner@snel.test");
        String siteUrl = "http://127.0.0.1:" + testSite.getAddress().getPort();
        siteUrlForMock = siteUrl;
        String siteId = call(post("/api/sites"), token, Map.of("url", siteUrl), 201).get("id").asString();

        // No crawl yet -> clear error instead of an LLM call on nothing.
        call(post("/api/sites/" + siteId + "/brand-profile"), token, null, 409);

        String crawlId = call(post("/api/sites/" + siteId + "/crawls"), token, Map.of(), 202).get("id").asString();
        awaitCrawl(crawlId, token);

        // First answer cites a page that was never shown to the model; the second one is correct.
        openAiContents.add(profileJson(siteUrl + "/prijzen"));
        openAiContents.add(profileJson(siteUrl + "/diensten"));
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
        assertThat(openAiRequests).hasSize(2);
        assertThat(openAiAuthHeaders).containsOnly("Bearer test-key");
        JsonNode first = json.readTree(openAiRequests.get(0));
        assertThat(first.get("model").asString()).isEqualTo("gpt-5.4-mini");
        assertThat(first.get("response_format").get("json_schema").get("strict").asBoolean()).isTrue();
        String firstUser = first.get("messages").get(1).get("content").asString();
        assertThat(firstUser).contains("<page url=\"" + siteUrl + "/\"").contains("020-123 4567")
                .doesNotContain("<nav>");
        JsonNode second = json.readTree(openAiRequests.get(1));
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

    private String register(String company, String email) throws Exception {
        String body = json.writeValueAsString(Map.of("companyName", company, "email", email,
                "password", "correct-horse-1"));
        String res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(res).get("accessToken").asString();
    }

    private JsonNode call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                          String token, Object body, int expectedStatus) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        String res = mvc.perform(req).andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(res);
    }

    private JsonNode awaitGet(String path, String token) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            var res = mvc.perform(get(path).header("Authorization", "Bearer " + token)).andReturn().getResponse();
            if (res.getStatus() == 200) {
                return json.readTree(res.getContentAsString());
            }
            Thread.sleep(200);
        }
        throw new AssertionError(path + " did not return 200 in time");
    }

    private JsonNode awaitLatestAudit(String siteId, String token) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            var res = mvc.perform(get("/api/sites/" + siteId + "/audits/latest")
                    .header("Authorization", "Bearer " + token)).andReturn().getResponse();
            if (res.getStatus() == 200) {
                return json.readTree(res.getContentAsString());
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Audit for site " + siteId + " did not complete in time");
    }

    private JsonNode awaitCrawl(String crawlId, String token) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            JsonNode c = call(get("/api/crawls/" + crawlId), token, null, 200);
            String st = c.get("status").asString();
            if (st.equals("COMPLETED") || st.equals("FAILED")) {
                return c;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Crawl " + crawlId + " did not finish in time");
    }

}
