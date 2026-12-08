package com.seogeo.content;

import com.seogeo.brand.SourcePage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class SeoChecklistTest {

    static final String SITE = "https://snel.nl/";

    static ContentContext ctx(List<SourcePage> others) {
        return new ContentContext(ContentType.NEW_PAGE, "lekkage amsterdam", List.of(), null, SITE, null,
                List.of(), Set.of("snel.nl/", "snel.nl/diensten"), others, null, null);
    }

    static String words(int n) {
        return java.util.stream.IntStream.range(0, n).mapToObj(i -> "woord" + i).collect(Collectors.joining(" "));
    }

    static Map<String, Check> byCode(List<Check> checks) {
        return checks.stream().collect(Collectors.toMap(Check::code, Function.identity()));
    }

    @Test
    void goodDraftPassesAllHardChecks() {
        ContentDraft d = new ContentDraft("Lekkage in Amsterdam? Snel geholpen | Snel BV",
                "Lekkage in Amsterdam? Wij zijn binnen een uur bij je en lossen het vakkundig op. Bel ons dag en nacht voor snelle hulp thuis.",
                "lekkage-amsterdam", "Lekkage in Amsterdam",
                "<p>Lekkage in Amsterdam opgelost.</p><h2>A</h2><p>" + words(520) + "</p><h2>B</h2>"
                        + "<a href=\"https://snel.nl/diensten\">x</a><a href=\"https://www.snel.nl/\">y</a>",
                List.of(new ContentDraft.Faq("q1", "a"), new ContentDraft.Faq("q2", "a"),
                        new ContentDraft.Faq("q3", "a")));
        List<Check> checks = SeoChecklist.run(d, ctx(List.of()), false);
        assertThat(checks).filteredOn(c -> !c.passed()).isEmpty();
    }

    @Test
    void catchesInventedLinksThinTextMissingKeywordAndDuplicates() {
        String copied = "<p>" + words(60) + "</p>";
        ContentDraft d = new ContentDraft("Onze diensten", "Kort", "x", "Diensten",
                copied + "<a href=\"https://snel.nl/prijzen\">prijzen</a>", List.of());
        var others = List.of(new SourcePage("https://snel.nl/diensten", "Onze diensten", words(60)));
        Map<String, Check> c = byCode(SeoChecklist.run(d, ctx(others), true));

        assertThat(c.get("NO_UNKNOWN_INTERNAL_LINKS").passed()).isFalse();
        assertThat(c.get("NO_UNKNOWN_INTERNAL_LINKS").message()).contains("https://snel.nl/prijzen");
        assertThat(c.get("WORD_COUNT").passed()).isFalse();
        assertThat(c.get("KEYWORD_IN_TITLE").passed()).isFalse();
        assertThat(c.get("UNIQUE_CONTENT").passed()).isFalse();
        assertThat(c.get("UNIQUE_TITLE").passed()).isFalse();
        assertThat(c.get("META_LENGTH").passed()).isFalse();
        assertThat(c.get("SAFE_HTML").passed()).isFalse();
    }

    @Test
    void keywordMatchIgnoresOrderAndCase() {
        assertThat(SeoChecklist.containsKeyword("Snelle hulp bij Lekkage in AMSTERDAM", "lekkage amsterdam")).isTrue();
        assertThat(SeoChecklist.containsKeyword("Lekkage in Utrecht", "lekkage amsterdam")).isFalse();
    }

    @Test
    void slugifyHandlesAccentsAndSymbols() {
        assertThat(SeoChecklist.slugify("  Café Ré-novatie: 24/7 Hulp! ")).isEqualTo("cafe-re-novatie-24-7-hulp");
        assertThat(SeoChecklist.slugify("!!!")).isEqualTo("page");
    }
}
