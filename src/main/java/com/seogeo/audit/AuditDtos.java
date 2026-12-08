package com.seogeo.audit;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditSummary(UUID id, UUID siteId, UUID crawlId, AuditStatus status, Integer score,
                               Integer technicalScore, Integer onPageScore, Integer aiScore,
                               Integer pagesAnalyzed, String error, Instant createdAt, Instant completedAt) {
        static AuditSummary from(Audit a) {
            return new AuditSummary(a.getId(), a.getSiteId(), a.getCrawlJobId(), a.getStatus(), a.getScore(),
                    a.getTechnicalScore(), a.getOnPageScore(), a.getAiScore(), a.getPagesAnalyzed(),
                    a.getError(), a.getCreatedAt(), a.getCompletedAt());
        }
    }

    public record IssueResponse(String code, IssueCategory category, Severity severity, String title,
                                String recommendation, int affectedCount, List<String> sampleUrls,
                                String detail) {
        static IssueResponse from(AuditIssue i) {
            return new IssueResponse(i.getCode().name(), i.getCategory(), i.getSeverity(), i.getCode().title,
                    i.getCode().recommendation, i.getAffectedCount(), i.getSampleUrls(), i.getDetail());
        }
    }

    public record AuditReport(AuditSummary audit, List<IssueResponse> issues) {
        static AuditReport of(Audit a, List<AuditIssue> issues) {
            return new AuditReport(AuditSummary.from(a), issues.stream()
                    .sorted(Comparator.comparing(AuditIssue::getSeverity)
                            .thenComparing(Comparator.comparingInt(AuditIssue::getAffectedCount).reversed()))
                    .map(IssueResponse::from).toList());
        }
    }
}
