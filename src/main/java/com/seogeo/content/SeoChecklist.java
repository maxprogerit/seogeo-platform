package com.seogeo.content;

import com.seogeo.brand.SourcePage;
import com.seogeo.crawl.UrlUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Deterministic, explainable checks. No LLM: the same draft always gets the same result. */
public final class SeoChecklist {

    static final double MAX_SIMILARITY = 0.35;

    private SeoChecklist() {
    }

    public static List<Check> run(ContentDraft d, ContentContext ctx, boolean sanitizerChangedHtml) {
        List<Check> checks = new ArrayList<>();
        Document body = Jsoup.parseBodyFragment(d.bodyHtml(), ctx.siteUrl());
        String text = body.text();
        int words = wordCount(text);
        String kw = ctx.targetKeyword();

        int titleLen = d.title().length();
        checks.add(Check.hard("TITLE_LENGTH", titleLen >= 10 && titleLen <= 65,
                "Title must be 10-65 characters (now " + titleLen + ")"));
        checks.add(Check.soft("TITLE_OPTIMAL_LENGTH", titleLen >= 30 && titleLen <= 60,
                "Title should be 30-60 characters (now " + titleLen + ")"));
        int metaLen = d.metaDescription().length();
        checks.add(Check.hard("META_LENGTH", metaLen >= 50 && metaLen <= 170,
                "Meta description must be 50-170 characters (now " + metaLen + ")"));
        checks.add(Check.soft("META_OPTIMAL_LENGTH", metaLen >= 120 && metaLen <= 160,
                "Meta description should be 120-160 characters (now " + metaLen + ")"));
        checks.add(Check.hard("H1_PRESENT", !d.h1().isBlank(), "H1 is empty"));
        checks.add(Check.soft("NO_H1_IN_BODY", body.select("h1").isEmpty(), "Body must not contain an <h1>"));
        checks.add(Check.hard("WORD_COUNT", words >= ctx.minWords(),
                "Body needs at least " + ctx.minWords() + " words (now " + words + ")"));

        checks.add(Check.hard("KEYWORD_IN_TITLE", containsKeyword(d.title(), kw),
                "Title must contain the target keyword '" + kw + "'"));
        checks.add(Check.soft("KEYWORD_IN_H1", containsKeyword(d.h1(), kw),
                "H1 should contain the target keyword '" + kw + "'"));
        checks.add(Check.soft("KEYWORD_IN_META", containsKeyword(d.metaDescription(), kw),
                "Meta description should contain the target keyword '" + kw + "'"));
        checks.add(Check.soft("KEYWORD_IN_INTRO", containsKeyword(firstWords(text, 100), kw),
                "The first 100 words should contain the target keyword '" + kw + "'"));

        checks.add(Check.soft("HAS_SECTIONS", body.select("h2").size() >= 2, "Use at least two <h2> sections"));
        int faq = d.faq().size();
        checks.add(Check.soft("FAQ_COUNT", faq >= 3 && faq <= 5, "Include 3-5 FAQ items (now " + faq + ")"));

        List<String> internal = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (Element a : body.select("a[href]")) {
            String href = a.absUrl("href");
            var uri = UrlUtils.parseHttp(href);
            if (uri != null && UrlUtils.sameSite(UrlUtils.parseHttp(ctx.siteUrl()).getHost(), uri.getHost())) {
                internal.add(href);
                if (!ctx.knownUrlKeys().contains(UrlUtils.comparisonKey(href))) {
                    unknown.add(href);
                }
            }
        }
        checks.add(Check.hard("NO_UNKNOWN_INTERNAL_LINKS", unknown.isEmpty(),
                "Remove links to pages that do not exist: " + String.join(", ", unknown)));
        checks.add(Check.soft("INTERNAL_LINKS", internal.size() >= 2,
                "Add at least 2 internal links from the candidate list (now " + internal.size() + ")"));

        Set<String> mine = Similarity.shingles(text);
        double worst = 0;
        String worstUrl = null;
        boolean titleClash = false;
        for (SourcePage p : ctx.otherPages()) {
            double sim = Similarity.jaccard(mine, Similarity.shingles(p.text()));
            if (sim > worst) {
                worst = sim;
                worstUrl = p.url();
            }
            if (p.title() != null && p.title().trim().equalsIgnoreCase(d.title().trim())) {
                titleClash = true;
            }
        }
        checks.add(Check.hard("UNIQUE_CONTENT", worst < MAX_SIMILARITY, String.format(Locale.ROOT,
                "Text is %.0f%% similar to %s; write original content", worst * 100, worstUrl)));
        checks.add(Check.hard("UNIQUE_TITLE", !titleClash, "Another page already uses this exact title"));
        checks.add(Check.soft("SAFE_HTML", !sanitizerChangedHtml,
                "Use only h2, h3, p, ul, ol, li, strong, em, a and blockquote; other markup was removed"));
        return checks;
    }

    /** All keyword tokens appear in the text, in any order ("loodgieter amsterdam" ~ "Loodgieter in Amsterdam"). */
    static boolean containsKeyword(String text, String keyword) {
        String hay = text.toLowerCase(Locale.ROOT);
        return Arrays.stream(keyword.toLowerCase(Locale.ROOT).split("\\s+"))
                .filter(t -> t.length() >= 2)
                .allMatch(hay::contains);
    }

    static int wordCount(String text) {
        return text.isBlank() ? 0 : text.trim().split("\\s+").length;
    }

    static String firstWords(String text, int n) {
        String[] w = text.trim().split("\\s+");
        return String.join(" ", Arrays.copyOf(w, Math.min(n, w.length)));
    }

    /** Deterministic slug: lowercase ASCII, hyphens, max 80 chars. */
    public static String slugify(String raw) {
        String s = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (s.length() > 80) {
            s = s.substring(0, 80).replaceAll("-+$", "");
        }
        return s.isEmpty() ? "page" : s;
    }
}
