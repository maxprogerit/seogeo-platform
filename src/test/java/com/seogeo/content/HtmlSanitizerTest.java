package com.seogeo.content;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HtmlSanitizerTest {

    @Test
    void removesScriptsHandlersAndDangerousLinks() {
        String dirty = "<h2 style=\"color:red\">Kop</h2><p onclick=\"steal()\">Tekst</p>"
                + "<script>alert(1)</script><img src=x onerror=alert(2)>"
                + "<a href=\"javascript:alert(3)\">bad</a><a href=\"/diensten\">ok</a>";
        String clean = HtmlSanitizer.clean(dirty, "https://snel.nl/");

        assertThat(clean).doesNotContain("script", "onclick", "onerror", "style", "javascript", "<img");
        assertThat(clean).contains("<h2>Kop</h2>", "<p>Tekst</p>", "href=\"https://snel.nl/diensten\"");
        assertThat(HtmlSanitizer.wouldChange(dirty, "https://snel.nl/")).isTrue();
        assertThat(HtmlSanitizer.wouldChange("<p>ok <strong>fine</strong></p>", "https://snel.nl/")).isFalse();
    }
}
