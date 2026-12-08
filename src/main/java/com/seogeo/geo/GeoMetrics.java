package com.seogeo.geo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Aggregates answers into visibility metrics. Pure function over stored answers,
 * so a run's summary can be recomputed at any time (e.g. after adding a competitor alias).
 */
public final class GeoMetrics {

    private GeoMetrics() {
    }

    public record AnswerFacts(UUID promptId, String promptText, String engine,
                              List<MentionDetector.Mention> mentions, boolean ownCited) {
    }

    /**
     * @param mentionRate share of answers that mention the brand
     * @param avgPosition average rank among tracked brands when mentioned (1 = named first)
     * @param firstPlace  answers where the brand is named before any other tracked brand
     */
    public record BrandStats(UUID brandId, String name, boolean own, int mentions, double mentionRate,
                             Double avgPosition, int firstPlace) {
    }

    /** Own brand with a 95% Wilson interval: with few samples the true rate can be far from the observed one. */
    public record Own(double mentionRate, double ciLow, double ciHigh, Double avgPosition, int citedAnswers) {
    }

    public record PromptStats(UUID promptId, String prompt, int answers, double ownMentionRate, String leader) {
    }

    /**
     * @param otherNames business names the assistants recommended that are not tracked yet (competitor candidates)
     */
    public record Summary(int answers, Own own, double shareOfVoice, List<BrandStats> brands,
                          List<PromptStats> prompts, Map<String, Double> ownMentionRateByEngine,
                          List<CompetitorCandidates.Candidate> otherNames) {

        public Summary withOtherNames(List<CompetitorCandidates.Candidate> names) {
            return new Summary(answers, own, shareOfVoice, brands, prompts, ownMentionRateByEngine, names);
        }
    }

    public static Summary compute(List<AnswerFacts> answers, List<GeoBrand> brands) {
        int n = answers.size();
        List<BrandStats> brandStats = new ArrayList<>();
        int totalMentions = 0;
        BrandStats own = null;
        for (GeoBrand b : brands) {
            List<MentionDetector.Mention> ms = answers.stream().flatMap(a -> a.mentions().stream())
                    .filter(m -> m.brandId().equals(b.getId())).toList();
            OptionalDouble avg = ms.stream().mapToInt(MentionDetector.Mention::position).average();
            BrandStats s = new BrandStats(b.getId(), b.getName(), b.isOwn(), ms.size(), rate(ms.size(), n),
                    avg.isPresent() ? avg.getAsDouble() : null,
                    (int) ms.stream().filter(m -> m.position() == 1).count());
            brandStats.add(s);
            totalMentions += ms.size();
            if (b.isOwn()) {
                own = s;
            }
        }
        brandStats.sort(Comparator.comparingInt(BrandStats::mentions).reversed().thenComparing(BrandStats::name));

        int ownMentions = own == null ? 0 : own.mentions();
        double[] ci = wilson(ownMentions, n);
        Own ownSummary = new Own(rate(ownMentions, n), ci[0], ci[1], own == null ? null : own.avgPosition(),
                (int) answers.stream().filter(AnswerFacts::ownCited).count());

        Map<UUID, List<AnswerFacts>> byPrompt = new LinkedHashMap<>();
        answers.forEach(a -> byPrompt.computeIfAbsent(a.promptId(), k -> new ArrayList<>()).add(a));
        List<PromptStats> prompts = new ArrayList<>();
        byPrompt.forEach((id, list) -> {
            long ownHits = list.stream().filter(GeoMetrics::mentionsOwn).count();
            Map<String, Integer> counts = new HashMap<>();
            list.forEach(a -> a.mentions().forEach(m -> counts.merge(m.name(), 1, Integer::sum)));
            // Most mentions wins; ties go to the alphabetically first name so results are stable.
            Comparator<Map.Entry<String, Integer>> byCount = Map.Entry.comparingByValue();
            Comparator<Map.Entry<String, Integer>> byName = (x, y) -> y.getKey().compareTo(x.getKey());
            String leader = counts.entrySet().stream().max(byCount.thenComparing(byName))
                    .map(Map.Entry::getKey).orElse(null);
            prompts.add(new PromptStats(id, list.getFirst().promptText(), list.size(), rate(ownHits, list.size()),
                    leader));
        });
        prompts.sort(Comparator.comparingDouble(PromptStats::ownMentionRate).thenComparing(PromptStats::prompt));

        Map<String, Double> byEngine = new LinkedHashMap<>();
        answers.stream().map(AnswerFacts::engine).distinct().sorted().forEach(e -> {
            List<AnswerFacts> list = answers.stream().filter(a -> a.engine().equals(e)).toList();
            byEngine.put(e, rate(list.stream().filter(GeoMetrics::mentionsOwn).count(), list.size()));
        });

        return new Summary(n, ownSummary, rate(ownMentions, totalMentions), brandStats, prompts, byEngine, List.of());
    }

    private static boolean mentionsOwn(AnswerFacts a) {
        return a.mentions().stream().anyMatch(MentionDetector.Mention::own);
    }

    private static double rate(long part, long whole) {
        return whole == 0 ? 0 : (double) part / whole;
    }

    /** 95% Wilson score interval for a proportion. */
    static double[] wilson(int successes, int n) {
        if (n == 0) {
            return new double[]{0, 0};
        }
        double z = 1.96;
        double p = (double) successes / n;
        double denom = 1 + z * z / n;
        double centre = (p + z * z / (2.0 * n)) / denom;
        double half = z * Math.sqrt(p * (1 - p) / n + z * z / (4.0 * n * n)) / denom;
        return new double[]{Math.max(0, centre - half), Math.min(1, centre + half)};
    }
}
