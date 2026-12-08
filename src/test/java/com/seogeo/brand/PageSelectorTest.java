package com.seogeo.brand;

import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.Page;
import com.seogeo.crawl.PageSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PageSelectorTest {

    private final CrawlJob crawl = new CrawlJob(UUID.randomUUID(), UUID.randomUUID(), 100);

    private Page page(String url, int depth, int status, String text) {
        return new Page(crawl, new PageSnapshot(url, depth, status, "text/html", 100, "T", null, null, 1, 0,
                null, null, true, text == null ? 0 : text.split(" ").length, 0, 0, false, List.of(), "nl",
                true, 0, 0, text, List.of()));
    }

    @Test
    void prefersHomeAndKeyPagesAndSkipsUselessOnes() {
        String text = "word ".repeat(100);
        List<SourcePage> selected = PageSelector.select(List.of(
                page("https://x.nl/blog/random-post", 2, 200, text),
                page("https://x.nl/over-ons", 1, 200, text),
                page("https://x.nl/", 0, 200, text),
                page("https://x.nl/diensten/lekkage", 2, 200, text),
                page("https://x.nl/broken", 1, 404, text),
                page("https://x.nl/empty", 1, 200, "too short")));

        assertThat(selected).extracting(SourcePage::url).containsExactly(
                "https://x.nl/", "https://x.nl/over-ons", "https://x.nl/diensten/lekkage",
                "https://x.nl/blog/random-post");
    }

    @Test
    void respectsTotalTextBudget() {
        String big = "a".repeat(PageSelector.MAX_CHARS_PER_PAGE + 5_000);
        List<Page> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(page("https://x.nl/p" + i, 1, 200, big));
        }
        List<SourcePage> selected = PageSelector.select(many);
        int total = selected.stream().mapToInt(p -> p.text().length()).sum();
        assertThat(total).isLessThanOrEqualTo(PageSelector.MAX_TOTAL_CHARS);
        assertThat(selected).allMatch(p -> p.text().length() <= PageSelector.MAX_CHARS_PER_PAGE);
    }
}
