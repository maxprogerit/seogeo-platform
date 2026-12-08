package com.seogeo;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared infrastructure for end-to-end tests: one Postgres container and three fake external
 * services (a small website, OpenAI and WordPress) for the whole test JVM, so the Spring
 * context can be cached across test classes.
 */
@SpringBootTest(properties = {
        "app.crawler.allow-private-hosts=true",
        "app.geo.concurrency=1", // deterministic budget-stop test
        "app.crawler.delay-between-requests=0ms",
        "app.jobs.poll-interval-ms=200",
        "spring.datasource.hikari.connection-timeout=2000"
})
@AutoConfigureMockMvc
abstract class IntegrationTestBase {

    static final JsonMapper JSON = JsonMapper.builder().build();

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static final HttpServer TEST_SITE = server();
    static final String SITE_URL;

    static {
        POSTGRES.start();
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
        TEST_SITE.createContext("/", ex -> {
            String body = pages.get(ex.getRequestURI().getPath());
            respond(ex, body == null ? 404 : 200,
                    ex.getRequestURI().getPath().endsWith(".txt") ? "text/plain" : "text/html; charset=utf-8",
                    body == null ? "not found" : body);
        });
        TEST_SITE.start();
        SITE_URL = "http://127.0.0.1:" + TEST_SITE.getAddress().getPort();
    }

    // ---------------------------------------------------------------- fake OpenAI

    /**
     * Answers by schema name: queued answers first, then a valid default. Records every request.
     */
    static final class FakeOpenAi {
        static final HttpServer SERVER = server();
        static final Map<String, Deque<String>> QUEUED = new ConcurrentHashMap<>();
        static final Map<String, Function<String, String>> DEFAULTS = new ConcurrentHashMap<>();
        static final List<JsonNode> REQUESTS = new CopyOnWriteArrayList<>();
        static final List<String> AUTH_HEADERS = new CopyOnWriteArrayList<>();

        static {
            SERVER.createContext("/v1/chat/completions", ex -> {
                JsonNode req = JSON.readTree(ex.getRequestBody().readAllBytes());
                REQUESTS.add(req);
                AUTH_HEADERS.add(ex.getRequestHeaders().getFirst("Authorization"));
                String schema = req.path("response_format").path("json_schema").path("name").asString();
                String content = QUEUED.computeIfAbsent(schema, k -> new ConcurrentLinkedDeque<>()).poll();
                if (content == null) {
                    content = DEFAULTS.getOrDefault(schema, s -> "{}").apply(SITE_URL);
                }
                respond(ex, 200, "application/json", JSON.writeValueAsString(Map.of(
                        "id", "chatcmpl-test", "model", "gpt-5.4-mini-2026-03-17",
                        "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                                "message", Map.of("role", "assistant", "content", content))),
                        "usage", Map.of("prompt_tokens", 12000, "completion_tokens", 1500))));
            });
            SERVER.start();
            DEFAULTS.put("brand_profile", site -> profileJson(site + "/diensten"));
            DEFAULTS.put("content_draft", site -> draftJson(site, ""));
            DEFAULTS.put("content_review", site -> reviewJson(true));
        }

        static void reset() {
            QUEUED.clear();
            REQUESTS.clear();
            AUTH_HEADERS.clear();
        }

        static void queue(String schema, String content) {
            QUEUED.computeIfAbsent(schema, k -> new ConcurrentLinkedDeque<>()).add(content);
        }

        static List<JsonNode> requests(String schema) {
            return REQUESTS.stream()
                    .filter(r -> schema.equals(r.path("response_format").path("json_schema").path("name").asString()))
                    .toList();
        }
    }

    // ---------------------------------------------------------------- fake WordPress

    static final class FakeWordPress {
        static final String USER = "editor";
        static final String APP_PASSWORD = "abcd efgh ijkl mnop";
        static final HttpServer SERVER = server();
        static final List<JsonNode> CREATED = new CopyOnWriteArrayList<>();
        static final String URL;

        static {
            String expected = "Basic " + java.util.Base64.getEncoder()
                    .encodeToString((USER + ":" + APP_PASSWORD).getBytes(StandardCharsets.UTF_8));
            SERVER.createContext("/wp-json/wp/v2/", ex -> {
                if (!expected.equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                    respond(ex, 401, "application/json", "{\"code\":\"rest_not_logged_in\"}");
                    return;
                }
                String path = ex.getRequestURI().getPath();
                if (path.endsWith("/users/me")) {
                    respond(ex, 200, "application/json",
                            "{\"name\":\"Editor\",\"capabilities\":{\"edit_pages\":true,\"publish_pages\":true}}");
                } else if (path.endsWith("/pages") && ex.getRequestMethod().equals("POST")) {
                    JsonNode body = JSON.readTree(ex.getRequestBody().readAllBytes());
                    CREATED.add(body);
                    long id = 100 + CREATED.size();
                    respond(ex, 201, "application/json", JSON.writeValueAsString(Map.of("id", id,
                            "link", "http://wp.test/" + body.path("slug").asString() + "/",
                            "status", body.path("status").asString())));
                } else {
                    respond(ex, 404, "application/json", "{}");
                }
            });
            SERVER.start();
            URL = "http://127.0.0.1:" + SERVER.getAddress().getPort();
        }
    }

    @DynamicPropertySource
    static void externalServices(DynamicPropertyRegistry r) {
        r.add("app.llm.base-url", () -> "http://127.0.0.1:" + FakeOpenAi.SERVER.getAddress().getPort() + "/v1");
        r.add("app.llm.api-key", () -> "test-key");
    }

    // ---------------------------------------------------------------- canned LLM answers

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

    /** A page that passes every hard check for keyword "lekkage amsterdam"; extraHtml is appended to the body. */
    static String draftJson(String site, String extraHtml) {
        String sentences = IntStream.rangeClosed(1, 55)
                .mapToObj(i -> "Situatie " + i + " vraagt om een eigen aanpak, daarom kijken we eerst rustig "
                        + "wat er precies aan de hand is.")
                .collect(Collectors.joining(" "));
        String body = "<p>Heb je last van lekkage in Amsterdam? Wij helpen je snel en vakkundig.</p>"
                + "<h2>Wat we doen</h2><p>" + sentences + "</p>"
                + "<h2>Meer weten</h2><p>Bekijk onze <a href=\"" + site + "/diensten\">diensten</a> of ga naar de "
                + "<a href=\"" + site + "/\">homepage</a>.</p>" + extraHtml;
        return JSON.writeValueAsString(Map.of(
                "title", "Lekkage in Amsterdam? Snel geholpen | Snel BV",
                "metaDescription", "Lekkage in Amsterdam? Loodgieter Snel BV is binnen een uur bij je. "
                        + "Bel 24/7 voor snelle en vakkundige hulp bij elke lekkage in huis.",
                "slug", "Lekkage Amsterdam!",
                "h1", "Lekkage in Amsterdam verhelpen",
                "bodyHtml", body,
                "faq", List.of(
                        Map.of("question", "Hoe snel zijn jullie er?", "answer", "Binnen een uur."),
                        Map.of("question", "Werken jullie 24/7?", "answer", "Ja, dag en nacht."),
                        Map.of("question", "Geven jullie garantie?", "answer", "Ja, 2 jaar op elke reparatie."))));
    }

    static String reviewJson(boolean pass) {
        return pass
                ? """
                  {"brandFitScore":9,"toneIssues":[],"unsupportedClaims":[],"otherIssues":[],
                   "verdict":"PASS","revisionInstructions":""}"""
                : """
                  {"brandFitScore":6,"toneIssues":["Uses formal u instead of je"],
                   "unsupportedClaims":[{"claim":"Gratis voorrijkosten","reason":"Not in the brand profile"}],
                   "otherIssues":[],"verdict":"REVISE","revisionInstructions":"1. Remove free call-out claim."}""";
    }

    // ---------------------------------------------------------------- API helpers

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;

    String register(String company, String email) throws Exception {
        String body = json.writeValueAsString(Map.of("companyName", company, "email", email,
                "password", "correct-horse-1"));
        String res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(res).get("accessToken").asString();
    }

    JsonNode call(MockHttpServletRequestBuilder req, String token, Object body, int expectedStatus) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        String res = mvc.perform(req).andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return res.isEmpty() ? null : json.readTree(res);
    }

    JsonNode awaitGet(String path, String token) throws Exception {
        return await(path, token, n -> true);
    }

    /** Polls until GET returns 200 and the body satisfies the condition. */
    JsonNode await(String path, String token, java.util.function.Predicate<JsonNode> done) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        JsonNode last = null;
        while (Instant.now().isBefore(deadline)) {
            var res = mvc.perform(get(path).header("Authorization", "Bearer " + token)).andReturn().getResponse();
            if (res.getStatus() == 200) {
                last = json.readTree(res.getContentAsString());
                if (done.test(last)) {
                    return last;
                }
            }
            Thread.sleep(200);
        }
        throw new AssertionError(path + " did not reach the expected state in time; last: " + last);
    }

    JsonNode awaitCrawl(String crawlId, String token) throws Exception {
        return await("/api/crawls/" + crawlId, token,
                c -> c.get("status").asString().equals("COMPLETED") || c.get("status").asString().equals("FAILED"));
    }

    /** Registers a tenant, adds the test site, crawls it and builds its brand profile. Returns {token, siteId}. */
    String[] readySite(String company, String email) throws Exception {
        String token = register(company, email);
        String siteId = call(post("/api/sites"), token, Map.of("url", SITE_URL), 201).get("id").asString();
        String crawlId = call(post("/api/sites/" + siteId + "/crawls"), token, Map.of(), 202).get("id").asString();
        awaitCrawl(crawlId, token);
        call(post("/api/sites/" + siteId + "/brand-profile"), token, null, 202);
        await("/api/sites/" + siteId + "/brand-profile", token, p -> p.get("status").asString().equals("READY"));
        return new String[]{token, siteId};
    }

    // ---------------------------------------------------------------- plumbing

    static HttpServer server() {
        try {
            return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void respond(HttpExchange ex, int code, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", contentType);
        ex.sendResponseHeaders(code, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
