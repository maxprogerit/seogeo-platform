package com.seogeo.content;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;
import java.util.UUID;

/** Immutable snapshot of a page's text and its quality report. */
@Entity
@Table(name = "content_versions")
public class ContentVersion {

    @Id
    private UUID id;
    @Column(name = "content_item_id", nullable = false)
    private UUID contentItemId;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(nullable = false)
    private int version;
    @Column(nullable = false)
    private String source;
    @Column(nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String draft;
    @Column(nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String quality;
    @Column(name = "quality_score", nullable = false)
    private int qualityScore;
    @Column(name = "hard_checks_passed", nullable = false)
    private boolean hardChecksPassed;
    private String model;
    @Column(name = "prompt_version")
    private String promptVersion;
    @Column(name = "llm_calls", nullable = false)
    private int llmCalls;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ContentVersion() {
    }

    public ContentVersion(ContentItem item, int version, String source, String draftJson, String qualityJson,
                          QualityReport q, String model, String promptVersion, int llmCalls) {
        this.id = UUID.randomUUID();
        this.contentItemId = item.getId();
        this.tenantId = item.getTenantId();
        this.version = version;
        this.source = source;
        this.draft = draftJson;
        this.quality = qualityJson;
        this.qualityScore = q.score();
        this.hardChecksPassed = q.hardChecksPassed();
        this.model = model;
        this.promptVersion = promptVersion;
        this.llmCalls = llmCalls;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public int getVersion() { return version; }
    public String getSource() { return source; }
    public String getDraft() { return draft; }
    public String getQuality() { return quality; }
    public int getQualityScore() { return qualityScore; }
    public boolean isHardChecksPassed() { return hardChecksPassed; }
    public String getModel() { return model; }
    public String getPromptVersion() { return promptVersion; }
    public int getLlmCalls() { return llmCalls; }
    public Instant getCreatedAt() { return createdAt; }
}
