package com.seogeo.geo;

import com.seogeo.crawl.UrlUtils;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds which tracked brands an AI answer mentions, in which order, and which URLs it cites.
 * Deterministic string matching: cheap, explainable, and re-runnable on stored answers.
 * Limitation: a brand described without its name ("a plumber on the Damrak") is not counted.
 */
public final class MentionDetector {

    static final int MIN_ALIAS_LENGTH = 3;
    private static final Pattern URL = Pattern.compile("https?://[^\\s)\\]>\"'<]+");
    private static final Pattern LEGAL_SUFFIX = Pattern.compile(
            "[\\s,]+(b\\.?v\\.?|v\\.?o\\.?f\\.?|n\\.?v\\.?|gmbh|ltd\\.?|inc\\.?|llc|d\\.?o\\.?o\\.?|s\\.?a\\.?)$",
            Pattern.CASE_INSENSITIVE);

    public record Mention(UUID brandId, String name, boolean own, int position) {
    }

    public record Analysis(List<Mention> mentions, Integer ownPosition, List<String> citedUrls, boolean ownCited) {
    }

    private MentionDetector() {
    }

    public static Analysis analyze(String answer, List<GeoBrand> brands, String siteHost) {
        String text = normalize(answer);
        record Hit(GeoBrand brand, int index) {
        }
        List<Hit> hits = new ArrayList<>();
        for (GeoBrand b : brands) {
            int first = Integer.MAX_VALUE;
            for (String alias : namesOf(b)) {
                Matcher m = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(normalize(alias))
                        + "(?![\\p{L}\\p{N}])").matcher(text);
                if (m.find()) {
                    first = Math.min(first, m.start());
                }
            }
            if (first != Integer.MAX_VALUE) {
                hits.add(new Hit(b, first));
            }
        }
        hits.sort(Comparator.comparingInt(Hit::index));
        List<Mention> mentions = new ArrayList<>();
        Integer ownPosition = null;
        for (int i = 0; i < hits.size(); i++) {
            GeoBrand b = hits.get(i).brand();
            mentions.add(new Mention(b.getId(), b.getName(), b.isOwn(), i + 1));
            if (b.isOwn()) {
                ownPosition = i + 1;
            }
        }

        Set<String> urls = new LinkedHashSet<>();
        Matcher m = URL.matcher(answer);
        while (m.find()) {
            urls.add(m.group().replaceAll("[.,;:!?]+$", ""));
        }
        String ownDomain = brands.stream().filter(GeoBrand::isOwn).map(GeoBrand::getDomain)
                .filter(d -> d != null && !d.isBlank()).findFirst().orElse(siteHost);
        boolean ownCited = urls.stream().map(UrlUtils::parseHttp)
                .anyMatch(u -> u != null && (UrlUtils.sameSite(u.getHost(), ownDomain)
                        || UrlUtils.sameSite(u.getHost(), siteHost)));
        return new Analysis(mentions, ownPosition, List.copyOf(urls), ownCited);
    }

    /** Name, aliases, the name without its legal suffix, and the domain; too-short ones are dropped. */
    static Set<String> namesOf(GeoBrand b) {
        Set<String> names = new LinkedHashSet<>();
        names.add(b.getName());
        names.add(stripLegalSuffix(b.getName()));
        names.addAll(b.getAliases());
        if (b.getDomain() != null) {
            names.add(b.getDomain());
        }
        names.removeIf(n -> n == null || n.trim().length() < MIN_ALIAS_LENGTH);
        return names;
    }

    public static String stripLegalSuffix(String name) {
        return LEGAL_SUFFIX.matcher(name.trim()).replaceAll("").trim();
    }

    static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replace('’', '\'');
    }
}
