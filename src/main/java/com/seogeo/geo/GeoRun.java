package com.seogeo.geo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "geo_runs")
public class GeoRun {

    public enum Status { QUEUED, RUNNING, COMPLETED, PARTIAL, FAILED }

    public enum Trigger { MANUAL, SCHEDULE }

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Trigger trigger;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false)
    private String[] engines;
    @Column(nullable = false)
    private int samples;
    @Column(name = "planned_answers", nullable = false)
    private int plannedAnswers;
    @Column(nullable = false)
    private int answers;
    @Column(name = "failed_answers", nullable = false)
    private int failedAnswers;
    @Column(name = "mention_rate")
    private BigDecimal mentionRate;
    @Column(name = "share_of_voice")
    private BigDecimal shareOfVoice;
    @Column(name = "avg_position")
    private BigDecimal avgPosition;
    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String summary;
    private String error;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "finished_at")
    private Instant finishedAt;

    protected GeoRun() {
    }

    public GeoRun(UUID tenantId, UUID siteId, Trigger trigger, List<String> engines, int samples, int plannedAnswers) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.status = Status.QUEUED;
        this.trigger = trigger;
        this.engines = engines.toArray(String[]::new);
        this.samples = samples;
        this.plannedAnswers = plannedAnswers;
        this.createdAt = Instant.now();
    }

    void start() {
        status = Status.RUNNING;
        error = null;
    }

    void finish(GeoMetrics.Summary s, String summaryJson, int failed, String stopReason) {
        answers = s.answers();
        failedAnswers = failed;
        mentionRate = scale(s.own().mentionRate(), 4);
        shareOfVoice = scale(s.shareOfVoice(), 4);
        avgPosition = s.own().avgPosition() == null ? null : scale(s.own().avgPosition(), 2);
        summary = summaryJson;
        error = stopReason;
        status = s.answers() == 0 ? Status.FAILED
                : stopReason != null || s.answers() < plannedAnswers ? Status.PARTIAL : Status.COMPLETED;
        finishedAt = Instant.now();
    }

    void fail(String message) {
        status = Status.FAILED;
        error = message;
        finishedAt = Instant.now();
    }

    private static BigDecimal scale(double v, int digits) {
        return BigDecimal.valueOf(v).setScale(digits, RoundingMode.HALF_UP);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getSiteId() { return siteId; }
    public Status getStatus() { return status; }
    public Trigger getTrigger() { return trigger; }
    public List<String> getEngines() { return engines == null ? List.of() : List.of(engines); }
    public int getSamples() { return samples; }
    public int getPlannedAnswers() { return plannedAnswers; }
    public int getAnswers() { return answers; }
    public int getFailedAnswers() { return failedAnswers; }
    public BigDecimal getMentionRate() { return mentionRate; }
    public BigDecimal getShareOfVoice() { return shareOfVoice; }
    public BigDecimal getAvgPosition() { return avgPosition; }
    public String getSummary() { return summary; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
