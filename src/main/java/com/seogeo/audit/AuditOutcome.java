package com.seogeo.audit;

import java.util.List;

public record AuditOutcome(int score, int technicalScore, int onPageScore, int aiScore, List<Finding> findings) {

    public record Finding(IssueType type, int affected, List<String> samples, String detail) {
    }
}
