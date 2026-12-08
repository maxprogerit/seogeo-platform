package com.seogeo.content;

import java.util.List;

/** The AI editor's verdict on a draft. Mirrors schemas/content-review.json. */
public record ContentReview(int brandFitScore, List<String> toneIssues, List<UnsupportedClaim> unsupportedClaims,
                            List<String> otherIssues, String verdict, String revisionInstructions) {

    public record UnsupportedClaim(String claim, String reason) {
    }

    public boolean passed() {
        return "PASS".equals(verdict) && unsupportedClaims.isEmpty() && brandFitScore >= 7;
    }
}
