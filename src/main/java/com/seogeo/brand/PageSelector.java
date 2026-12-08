package com.seogeo.brand;

import com.seogeo.crawl.Page;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Picks the pages that say the most about the business (home, about, services, pricing, contact)
 * within a fixed text budget, so prompt size and cost stay predictable.
 */
public final class PageSelector {

    static final int MAX_PAGES = 12;
    static final int MAX_CHARS_PER_PAGE = 8_000;
    static final int MAX_TOTAL_CHARS = 60_000;
    static final int MIN_TEXT_CHARS = 100;

    private static final Pattern KEY_PAGE = Pattern.compile(
            "over-?ons|about|wie-?zijn-?wij|team|diensten|dienst|services?|aanbod|werkwijze|"
                    + "prijzen|tarieven|pricing|contact|faq|veelgestelde|reviews|ervaringen|werkgebied");

    private PageSelector() {
    }

    public static List<SourcePage> select(List<Page> pages) {
        List<Page> ranked = pages.stream()
                .filter(p -> p.getStatusCode() != null && p.getStatusCode() == 200)
                .filter(p -> p.getContentText() != null && p.getContentText().length() >= MIN_TEXT_CHARS)
                .sorted(Comparator.comparingDouble(PageSelector::priority).reversed()
                        .thenComparing(Page::getUrl))
                .toList();

        List<SourcePage> out = new java.util.ArrayList<>();
        int total = 0;
        for (Page p : ranked) {
            if (out.size() >= MAX_PAGES || total >= MAX_TOTAL_CHARS) {
                break;
            }
            String text = p.getContentText();
            int room = Math.min(MAX_CHARS_PER_PAGE, MAX_TOTAL_CHARS - total);
            if (text.length() > room) {
                text = text.substring(0, room);
            }
            out.add(new SourcePage(p.getUrl(), p.getTitle(), text));
            total += text.length();
        }
        return out;
    }

    static double priority(Page p) {
        double score = 0;
        if (p.getDepth() == 0) {
            score += 100;
        }
        if (KEY_PAGE.matcher(p.getUrl().toLowerCase(Locale.ROOT)).find()) {
            score += 50;
        }
        score -= p.getDepth() * 10;
        score += Math.min(p.getWordCount() == null ? 0 : p.getWordCount(), 1500) / 100.0;
        return score;
    }
}
