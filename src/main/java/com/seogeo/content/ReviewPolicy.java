package com.seogeo.content;

import com.seogeo.site.ReviewMode;

import java.util.UUID;

/** Decides whether a finished version waits for a human or is approved automatically. */
public final class ReviewPolicy {

    private ReviewPolicy() {
    }

    public static boolean autoApprove(ReviewMode mode, int spotCheckPercent, QualityReport q, UUID itemId) {
        boolean clean = q.hardChecksPassed() && q.review() != null && q.review().passed();
        return switch (mode) {
            case APPROVE_ALL -> false;
            case AUTOPILOT -> clean;
            // Deterministic sample: the same item always lands on the same side, which keeps tests and audits simple.
            case SPOT_CHECK -> clean && Math.floorMod(itemId.hashCode(), 100) >= spotCheckPercent;
        };
    }
}
