package com.seogeo.content;

import com.seogeo.site.ReviewMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewPolicyTest {

    static final ContentReview PASS = new ContentReview(9, List.of(), List.of(), List.of(), "PASS", "");
    static final QualityReport CLEAN = QualityReport.of(List.of(Check.hard("X", true, "")), PASS);
    static final QualityReport HARD_FAIL = QualityReport.of(List.of(Check.hard("X", false, "")), PASS);
    static final QualityReport REVIEW_FAIL = QualityReport.of(List.of(Check.hard("X", true, "")),
            new ContentReview(5, List.of("tone"), List.of(), List.of(), "REVISE", "fix"));

    @Test
    void autopilotApprovesOnlyCleanContent() {
        UUID id = UUID.randomUUID();
        assertThat(ReviewPolicy.autoApprove(ReviewMode.AUTOPILOT, 0, CLEAN, id)).isTrue();
        assertThat(ReviewPolicy.autoApprove(ReviewMode.AUTOPILOT, 0, HARD_FAIL, id)).isFalse();
        assertThat(ReviewPolicy.autoApprove(ReviewMode.AUTOPILOT, 0, REVIEW_FAIL, id)).isFalse();
        assertThat(ReviewPolicy.autoApprove(ReviewMode.APPROVE_ALL, 0, CLEAN, id)).isFalse();
    }

    @Test
    void spotCheckSamplesRoughlyTheConfiguredShare() {
        long reviewed = IntStream.range(0, 2000).filter(i ->
                !ReviewPolicy.autoApprove(ReviewMode.SPOT_CHECK, 20, CLEAN, UUID.randomUUID())).count();
        assertThat(reviewed).isBetween(300L, 500L); // ~20% of 2000
        assertThat(ReviewPolicy.autoApprove(ReviewMode.SPOT_CHECK, 0, HARD_FAIL, UUID.randomUUID())).isFalse();
    }

    @Test
    void scoreCombinesChecksAndBrandFit() {
        assertThat(CLEAN.score()).isEqualTo(97); // 0.7 * 100 + 0.3 * 90
        assertThat(HARD_FAIL.hardChecksPassed()).isFalse();
        assertThat(HARD_FAIL.score()).isEqualTo(87); // 0.7 * 85 + 0.3 * 90 = 86.5
    }
}
