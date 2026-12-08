package com.seogeo.content;

import java.util.List;

/** Everything known about a version's quality; stored as JSON next to the draft. */
public record QualityReport(List<Check> checks, ContentReview review, int score, boolean hardChecksPassed) {

    static final int HARD_PENALTY = 15;
    static final int SOFT_PENALTY = 4;

    static QualityReport of(List<Check> checks, ContentReview review) {
        int checksScore = 100;
        for (Check c : checks) {
            if (!c.passed()) {
                checksScore -= c.level() == Check.Level.HARD ? HARD_PENALTY : SOFT_PENALTY;
            }
        }
        checksScore = Math.max(0, checksScore);
        // 70% checks, 30% editor's brand fit; integer math so equal inputs always give equal scores.
        int score = review == null ? checksScore
                : (7 * checksScore + 30 * Math.clamp(review.brandFitScore(), 0, 10) + 5) / 10;
        boolean hardPassed = checks.stream().noneMatch(Check::failedHard);
        return new QualityReport(List.copyOf(checks), review, score, hardPassed);
    }

    /** Problems the writer must fix, in the words the next prompt will use. */
    List<String> problemsForRevision() {
        List<String> out = new java.util.ArrayList<>();
        checks.stream().filter(c -> !c.passed()).forEach(c -> out.add(c.message()));
        if (review != null && !review.passed() && review.revisionInstructions() != null
                && !review.revisionInstructions().isBlank()) {
            out.add("Editor: " + review.revisionInstructions());
        }
        return out;
    }

    boolean needsRevision() {
        return !hardChecksPassed || (review != null && !review.passed());
    }
}
