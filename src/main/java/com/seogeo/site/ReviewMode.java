package com.seogeo.site;

/** How much human review generated content needs before it is published. */
public enum ReviewMode {
    /** Every page waits for approval. */
    APPROVE_ALL,
    /** A share of pages that passed every check is approved automatically; the rest wait. */
    SPOT_CHECK,
    /** Everything that passes every check is approved automatically. Failed checks still wait. */
    AUTOPILOT
}
