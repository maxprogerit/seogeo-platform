package com.seogeo.content;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

/**
 * LLM output ends up on a customer's live website, so it is treated like user input:
 * only a small set of formatting tags survives, links only http(s).
 */
public final class HtmlSanitizer {

    private static final Safelist SAFELIST = new Safelist()
            .addTags("h2", "h3", "h4", "p", "ul", "ol", "li", "strong", "em", "a", "br", "blockquote")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https");

    private HtmlSanitizer() {
    }

    public static String clean(String html, String baseUrl) {
        Document.OutputSettings out = new Document.OutputSettings().prettyPrint(false);
        return Jsoup.clean(html, baseUrl, SAFELIST.preserveRelativeLinks(false), out);
    }

    /** True when sanitizing changed the markup, i.e. the model produced something disallowed. */
    public static boolean wouldChange(String html, String baseUrl) {
        String normalized = Jsoup.parseBodyFragment(html, baseUrl).body().html();
        String cleaned = Jsoup.parseBodyFragment(clean(html, baseUrl), baseUrl).body().html();
        return !normalized.equals(cleaned);
    }
}
