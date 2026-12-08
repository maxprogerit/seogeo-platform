package com.seogeo.geo;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GeoMetricsTest {

    static final UUID T = UUID.randomUUID(), S = UUID.randomUUID();
    final GeoBrand own = new GeoBrand(T, S, "Snel", List.of(), null, true);
    final GeoBrand rival = new GeoBrand(T, S, "Rapid", List.of(), null, false);
    final UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID();

    MentionDetector.Mention m(GeoBrand b, int pos) {
        return new MentionDetector.Mention(b.getId(), b.getName(), b.isOwn(), pos);
    }

    @Test
    void wilsonIntervalMatchesReferenceValues() {
        double[] ci = GeoMetrics.wilson(5, 10);
        assertThat(ci[0]).isCloseTo(0.2366, within(1e-3));
        assertThat(ci[1]).isCloseTo(0.7634, within(1e-3));
        assertThat(GeoMetrics.wilson(0, 10)[0]).isZero();
        assertThat(GeoMetrics.wilson(0, 0)).containsExactly(0, 0);
    }

    @Test
    void computesRatesShareOfVoiceLeadersAndPerEngine() {
        List<GeoMetrics.AnswerFacts> a = new ArrayList<>();
        // prompt 1: we are mentioned in 2 of 2 answers, first once, second once
        a.add(new GeoMetrics.AnswerFacts(p1, "loodgieter amsterdam", "openai", List.of(m(own, 1), m(rival, 2)), true));
        a.add(new GeoMetrics.AnswerFacts(p1, "loodgieter amsterdam", "gemini", List.of(m(rival, 1), m(own, 2)), false));
        // prompt 2: only the rival
        a.add(new GeoMetrics.AnswerFacts(p2, "riool verstopt", "openai", List.of(m(rival, 1)), false));
        a.add(new GeoMetrics.AnswerFacts(p2, "riool verstopt", "gemini", List.of(), false));

        var s = GeoMetrics.compute(a, List.of(own, rival));
        assertThat(s.answers()).isEqualTo(4);
        assertThat(s.own().mentionRate()).isEqualTo(0.5);
        assertThat(s.own().avgPosition()).isEqualTo(1.5);
        assertThat(s.own().citedAnswers()).isEqualTo(1);
        assertThat(s.shareOfVoice()).isEqualTo(2.0 / 5);
        assertThat(s.brands().getFirst().name()).isEqualTo("Rapid");
        assertThat(s.brands().getFirst().firstPlace()).isEqualTo(2);
        // weakest prompt first, so the dashboard shows where to work
        assertThat(s.prompts().getFirst().prompt()).isEqualTo("riool verstopt");
        assertThat(s.prompts().getFirst().leader()).isEqualTo("Rapid");
        assertThat(s.prompts().get(1).leader()).isEqualTo("Rapid"); // tie 2-2, alphabetical
        assertThat(s.ownMentionRateByEngine()).containsEntry("openai", 0.5).containsEntry("gemini", 0.5);
    }

    @Test
    void emptyRunGivesZeroes() {
        var s = GeoMetrics.compute(List.of(), List.of(own));
        assertThat(s.own().mentionRate()).isZero();
        assertThat(s.shareOfVoice()).isZero();
        assertThat(s.own().avgPosition()).isNull();
    }
}
