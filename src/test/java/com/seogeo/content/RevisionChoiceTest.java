package com.seogeo.content;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RevisionChoiceTest {

    private static QualityReport report(int score, boolean hardPassed) {
        return new QualityReport(List.of(), null, score, hardPassed);
    }

    @Test
    void aRevisionThatBreaksARequiredCheckLosesEvenWithAHigherScore() {
        // Seen live: the editor asked for changes, the model shortened the page below the word minimum.
        assertThat(ContentPipeline.preferRevision(report(80, true), report(84, false))).isFalse();
    }

    @Test
    void aRevisionThatFixesARequiredCheckWins() {
        assertThat(ContentPipeline.preferRevision(report(90, false), report(70, true))).isTrue();
    }

    @Test
    void otherwiseTheHigherScoreWins() {
        assertThat(ContentPipeline.preferRevision(report(80, true), report(85, true))).isTrue();
        assertThat(ContentPipeline.preferRevision(report(85, true), report(80, true))).isFalse();
    }
}
