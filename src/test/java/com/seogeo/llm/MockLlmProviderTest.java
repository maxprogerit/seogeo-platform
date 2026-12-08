package com.seogeo.llm;

import com.seogeo.brand.BrandProfileData;
import com.seogeo.content.ContentDraft;
import com.seogeo.content.ContentReview;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The demo depends on the mock giving output that the real validators accept. */
class MockLlmProviderTest {

    final JsonMapper json = JsonMapper.builder().build();
    final MockLlmProvider mock = new MockLlmProvider(new LlmProperties("http://x", "", "gpt-5.4-mini",
            Duration.ofSeconds(5), 1000, BigDecimal.ONE, null, Map.of()), json, null);
    final UUID tenant = UUID.randomUUID();

    LlmResponse ask(String schema, String user) {
        return mock.complete(LlmRequest.structured(tenant, "test", "v1", "system", List.of(LlmRequest.Message.user(user)),
                schema, Map.of("type", "object")));
    }

    @Test
    void buildsBrandProfileFromThePagesItWasShown() {
        String pages = """
                <page url="https://snel.example/" title="Plumber in Amsterdam | Northside Plumbing">
                Northside Plumbing fixes leaks in Amsterdam. Every repair comes with a 2 year guarantee. Call 020 555 0142.
                </page>

                <page url="https://snel.example/leak-repair" title="Leak repair | Northside Plumbing">
                We find leaks fast in Amsterdam and fix them in one visit.
                </page>
                """;
        LlmResponse r = ask("brand_profile", pages);
        BrandProfileData p = json.readValue(r.content(), BrandProfileData.class);
        assertThat(p.businessName()).isEqualTo("Northside Plumbing");
        assertThat(p.language()).isEqualTo("en");
        assertThat(p.serviceArea().primaryLocation()).isEqualTo("Amsterdam");
        assertThat(p.services()).extracting(BrandProfileData.Service::sourceUrl).containsExactly("https://snel.example/leak-repair");
        assertThat(p.usps()).extracting(BrandProfileData.Usp::claim).anyMatch(c -> c.contains("2 year guarantee"));
        assertThat(p.contact().phone()).isEqualTo("020 555 0142");
        assertThat(r.inputTokens()).isPositive();
    }

    @Test
    void writesADraftThatMeetsTheHardChecks() {
        String user = """
                <brand_profile>
                {"businessName":"Northside Plumbing","serviceArea":{"primaryLocation":"Amsterdam"}}
                </brand_profile>

                Task: write a new page
                Target keyword: emergency plumber amsterdam

                Internal link candidates (use only these):
                - https://snel.example/ (Home)
                - https://snel.example/leak-repair (Leak repair)
                """;
        ContentDraft d = json.readValue(ask("content_draft", user).content(), ContentDraft.class);
        assertThat(d.title().toLowerCase()).contains("emergency plumber amsterdam");
        assertThat(d.title()).contains("Amsterdam").hasSizeBetween(10, 65);
        assertThat(d.metaDescription()).hasSizeBetween(50, 170);
        String text = Jsoup.parse(d.bodyHtml()).text();
        assertThat(text.split("\\s+").length).isGreaterThan(550);
        assertThat(Jsoup.parse(d.bodyHtml()).select("a[href]").eachAttr("href"))
                .containsExactly("https://snel.example/", "https://snel.example/leak-repair");
        assertThat(d.faq()).hasSizeBetween(3, 5);
    }

    @Test
    void reviewAndSuggestionsAreValid() {
        ContentReview review = json.readValue(ask("content_review", "<draft>{}</draft>").content(), ContentReview.class);
        assertThat(review.brandFitScore()).isBetween(7, 9);
        String brand = """
                <brand_profile>
                {"services":[{"name":"Leak repair"}],"serviceArea":{"primaryLocation":"Amsterdam"}}
                </brand_profile>""";
        String prompts = ask("geo_prompts", brand).content();
        assertThat(prompts).contains("best leak repair in Amsterdam").doesNotContain("Northside");
    }
}
