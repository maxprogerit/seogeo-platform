package com.seogeo.cms;

import com.seogeo.crawl.HttpFetcher;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * WordPress REST API with an application password (Users -> Profile -> Application Passwords).
 * The customer's URL is user input, so every request goes through the same SSRF guard as the crawler.
 */
@Component
public class WordPressClient {

    public record Credentials(String baseUrl, String username, String password) {
    }

    public record Post(long id, String link, String status) {
    }

    private final HttpFetcher guard;
    private final JsonMapper json;
    private final SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();

    public WordPressClient(HttpFetcher guard, JsonMapper json) {
        this.guard = guard;
        this.json = json;
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(60));
    }

    /** Confirms the credentials work and the user may edit pages. Returns the WordPress display name. */
    public String verify(Credentials c) {
        JsonNode me = json.readTree(exchange(c, client(c).get().uri("/wp-json/wp/v2/users/me?context=edit")));
        JsonNode caps = me.path("capabilities");
        if (!caps.path("edit_pages").asBoolean(false) || !caps.path("publish_pages").asBoolean(false)) {
            throw new CmsException("This WordPress user cannot edit and publish pages", false, null);
        }
        return me.path("name").asString("");
    }

    public Post createPage(Credentials c, Map<String, Object> payload) {
        String body = exchange(c, client(c).post().uri("/wp-json/wp/v2/pages")
                .contentType(MediaType.APPLICATION_JSON).body(json.writeValueAsString(payload)));
        JsonNode n = json.readTree(body);
        return new Post(n.path("id").asLong(), n.path("link").asString(null), n.path("status").asString(null));
    }

    private RestClient client(Credentials c) {
        URI base = URI.create(c.baseUrl());
        guard.checkHost(base);
        String basic = Base64.getEncoder().encodeToString(
                (c.username() + ":" + c.password()).getBytes(StandardCharsets.UTF_8));
        return RestClient.builder().baseUrl(c.baseUrl()).requestFactory(factory)
                .defaultHeader("Authorization", "Basic " + basic).build();
    }

    private String exchange(Credentials c, RestClient.RequestHeadersSpec<?> request) {
        try {
            return request.retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            int code = e.getStatusCode().value();
            String msg = switch (code) {
                case 401, 403 -> "WordPress rejected the credentials or permissions (HTTP " + code + ")";
                case 404 -> "WordPress REST API not found at " + c.baseUrl() + " (HTTP 404)";
                default -> "WordPress HTTP " + code;
            };
            throw new CmsException(msg, code == 429 || code >= 500, e);
        } catch (ResourceAccessException e) {
            throw new CmsException("WordPress unreachable: " + e.getMessage(), true, e);
        }
    }
}
