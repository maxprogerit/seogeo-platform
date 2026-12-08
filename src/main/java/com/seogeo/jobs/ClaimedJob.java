package com.seogeo.jobs;

import java.util.UUID;

public record ClaimedJob(long id, String type, UUID tenantId, String payload, int attempts, int maxAttempts) {

    public boolean isLastAttempt() {
        return attempts >= maxAttempts;
    }
}
