package com.seogeo.geo;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds business names the assistants recommend that nobody tracks yet, so a customer learns who the AI suggests
 * instead of them. Heuristic, no LLM: assistants format recommendations as list items with a bold name
 * ("- **De Loodgieter Amsterdam** — ..."), so bold names at the start of list items are candidates. Generic advice
 * in bold ("**24/7 availability**") is filtered by a stop list and by requiring the name to start with a capital.
 * A name must appear in at least two answers. Output is a suggestion for the user, never added automatically.
 */
public final class CompetitorCandidates {

    public record Candidate(String name, int answers) {
    }

    private static final Pattern LIST_ITEM_BOLD = Pattern.compile(
            "(?m)^\\s*(?:\\d+[.)]|[-*•])\\s+\\*\\*([^*\\n]{3,60}?)\\*\\*");
    private static final Pattern HEADING_BOLD = Pattern.compile("(?m)^\\s*#{1,4}\\s+(?:\\d+[.)]\\s+)?([^\\n#]{3,60})$");
    private static final Set<String> STOP_FIRST_WORDS = Set.of("use", "check", "clear", "call", "turn", "switch", "put",
            "ask", "look", "search", "compare", "read", "recent", "reviews", "ability", "if", "for", "best", "tip",
            "tips", "note", "option", "options", "price", "prices", "cost", "costs", "budget", "cheap", "fast",
            "emergency", "local", "online", "google", "trustpilot", "werkspot", "kvk", "what", "how", "why", "when",
            "where", "which", "who", "step", "steps", "first", "second", "third", "final", "bottom", "quick", "short",
            "summary", "my", "our", "your", "a", "an", "the", "insurance", "warranty", "guarantee", "licensed",
            "certified", "same-day", "24/7", "availability", "transparent", "fixed", "free", "good", "great",
            "reliable", "experience", "experienced", "location", "area", "service", "services", "type", "size", "important", "warning", "caution", "vat", "btw", "example", "typical", "average",
            "total", "pro", "cons", "pros", "yes", "no");

    private static final Set<String> CONNECTORS = Set.of("in", "de", "van", "der", "den", "het", "the", "and", "of",
            "for", "en", "te", "aan", "op", "bij", "&", "a", "s", "du", "la", "le", "et");

    private CompetitorCandidates() {
    }

    /**
     * @param questions the prompts that were asked: a "name" made only of their words ("Plumber", "Amsterdam
     *                  Plumbers") is the assistant echoing the question, not a firm
     */
    public static List<Candidate> extract(List<String> answers, List<GeoBrand> tracked, List<String> questions,
                                          int limit) {
        Set<String> questionWords = new HashSet<>();
        questions.forEach(q -> questionWords.addAll(words(q)));
        Set<String> trackedKeys = new HashSet<>();
        for (GeoBrand b : tracked) {
            MentionDetector.namesOf(b).forEach(n -> trackedKeys.add(key(n)));
        }
        Map<String, String> display = new LinkedHashMap<>();
        Map<String, Integer> count = new HashMap<>();
        for (String answer : answers) {
            Set<String> inThisAnswer = new HashSet<>();
            for (Pattern p : List.of(LIST_ITEM_BOLD, HEADING_BOLD)) {
                Matcher m = p.matcher(answer);
                while (m.find()) {
                    String name = clean(m.group(1));
                    if (looksLikeName(name) && !isTracked(key(name), trackedKeys) && !echoes(name, questionWords)) {
                        String k = key(name);
                        display.putIfAbsent(k, name);
                        inThisAnswer.add(k);
                    }
                }
            }
            inThisAnswer.forEach(k -> count.merge(k, 1, Integer::sum));
        }
        String corpus = String.join("\n", answers);
        return count.entrySet().stream()
                .filter(e -> e.getValue() >= 2)
                .filter(e -> !writtenInLowercase(display.get(e.getKey()), corpus))
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .limit(limit)
                .map(e -> new Candidate(display.get(e.getKey()), e.getValue()))
                .toList();
    }

    static String clean(String raw) {
        return raw.replaceAll("[*_`]", "").replaceAll("\\s*\\([^)]*\\)", "").replaceAll("\\s*[:–—-]\\s*$", "").replaceAll("\\s+", " ").trim();
    }

    static boolean looksLikeName(String s) {
        if (s.length() < 3 || s.length() > 60 || !Character.isUpperCase(s.codePointAt(0))) {
            return false;
        }
        String[] words = s.split(" ");
        if (words.length > 6 || s.endsWith("?") || s.contains("/") || s.matches(".*\\d{3,}.*")) {
            return false;
        }
        if (STOP_FIRST_WORDS.contains(words[0].toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\d/-]", ""))) {
            return false;
        }
        // Firms are written in Title Case ("De Loodgieter Amsterdam"); advice is sentence case ("Hourly rate").
        for (String word : words) {
            for (String part : word.split("-")) {
                String w = part.replaceAll("^[^\\p{L}\\d]+", "");
                if (w.isEmpty() || CONNECTORS.contains(w.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                int c = w.codePointAt(0);
                if (!Character.isUpperCase(c) && !Character.isDigit(c)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * A firm's name keeps its capitals everywhere; a common noun put in bold ("**Severity**", "**Loodgieter**")
     * shows up in lowercase somewhere else in the answers.
     */
    static boolean writtenInLowercase(String name, String corpus) {
        Matcher m = Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(name) + "(?![\\p{L}\\d])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(corpus);
        while (m.find()) {
            boolean inUrl = m.start() > 0 && ".:/@".indexOf(corpus.charAt(m.start() - 1)) >= 0
                    || corpus.startsWith(".", m.end()) && m.end() + 1 < corpus.length()
                    && Character.isLetter(corpus.charAt(m.end() + 1));
            if (!inUrl && Character.isLowerCase(corpus.codePointAt(m.start()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean echoes(String name, Set<String> questionWords) {
        List<String> ws = words(name).stream().filter(w -> !CONNECTORS.contains(w)).toList();
        return ws.stream().allMatch(w -> questionWords.contains(w) || questionWords.contains(w.replaceAll("s$", "")));
    }

    private static List<String> words(String s) {
        return List.of(key(s).split(" ")).stream().filter(w -> !w.isEmpty()).toList();
    }

    private static boolean isTracked(String k, Set<String> trackedKeys) {
        return trackedKeys.stream().anyMatch(t -> k.equals(t) || k.contains(t) || t.contains(k));
    }

    private static String key(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("\\b(b\\.?v\\.?|bv|vof|gmbh|ltd|inc|llc)\\b", "").replaceAll("[^\\p{L}\\d]+", " ").trim();
    }
}
