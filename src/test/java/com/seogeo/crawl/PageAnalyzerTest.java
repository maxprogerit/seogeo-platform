package com.seogeo.crawl;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PageAnalyzerTest {

    @Test
    void extractsOnPageFacts() {
        String html = """
                <html><head>
                  <title> Loodgieter Amsterdam </title>
                  <meta name="description" content="24/7 service">
                  <link rel="canonical" href="/diensten">
                  <script type="application/ld+json">{"@type":"LocalBusiness"}</script>
                </head><body>
                  <h1>Loodgieter</h1><h1>Second</h1>
                  <p>Snel en betrouwbaar</p>
                  <a href="/contact">Contact</a>
                  <a href="https://www.example.nl/over">Over</a>
                  <a href="/login" rel="nofollow">Login</a>
                  <a href="https://other.com">Partner</a>
                </body></html>""";

        PageSnapshot s = PageAnalyzer.analyze(Jsoup.parse(html, "https://example.nl/diensten"),
                "https://example.nl/diensten", 1, 200, "text/html", 120, null, "example.nl");

        assertThat(s.title()).isEqualTo("Loodgieter Amsterdam");
        assertThat(s.metaDescription()).isEqualTo("24/7 service");
        assertThat(s.canonical()).isEqualTo("https://example.nl/diensten");
        assertThat(s.h1()).isEqualTo("Loodgieter");
        assertThat(s.h1Count()).isEqualTo(2);
        assertThat(s.hasJsonLd()).isTrue();
        assertThat(s.indexable()).isTrue();
        assertThat(s.internalLinks()).isEqualTo(3);
        assertThat(s.externalLinks()).isEqualTo(1);
        assertThat(s.discoveredInternalUrls())
                .containsExactly("https://example.nl/contact", "https://www.example.nl/over");
    }

    @Test
    void noindexMakesPageNonIndexable() {
        PageSnapshot s = PageAnalyzer.analyze(
                Jsoup.parse("<html><head><meta name=robots content='noindex,follow'></head><body></body></html>"),
                "https://example.nl/", 0, 200, "text/html", 10, null, "example.nl");
        assertThat(s.indexable()).isFalse();
        assertThat(s.wordCount()).isZero();
    }
}
