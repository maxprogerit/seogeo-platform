package com.seogeo.geo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "geo_answers")
public class GeoAnswer {

    @Id
    private UUID id;
    @Column(name = "run_id", nullable = false)
    private UUID runId;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "prompt_id")
    private UUID promptId;
    @Column(name = "prompt_text", nullable = false)
    private String promptText;
    @Column(nullable = false)
    private String engine;
    private String model;
    @Column(name = "sample_no", nullable = false)
    private int sampleNo;
    @Column(name = "answer_text", nullable = false)
    private String answerText;
    @Column(nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String mentions;
    @Column(name = "own_position")
    private Integer ownPosition;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "cited_urls", nullable = false)
    private String[] citedUrls;
    @Column(name = "own_cited", nullable = false)
    private boolean ownCited;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GeoAnswer() {
    }

    public GeoAnswer(GeoRun run, GeoPrompt prompt, String engine, String model, int sampleNo, String answerText,
                     String mentionsJson, Integer ownPosition, List<String> citedUrls, boolean ownCited) {
        this.id = UUID.randomUUID();
        this.runId = run.getId();
        this.tenantId = run.getTenantId();
        this.promptId = prompt.getId();
        this.promptText = prompt.getText();
        this.engine = engine;
        this.model = model;
        this.sampleNo = sampleNo;
        this.answerText = answerText;
        this.mentions = mentionsJson;
        this.ownPosition = ownPosition;
        this.citedUrls = citedUrls.toArray(String[]::new);
        this.ownCited = ownCited;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getPromptId() { return promptId; }
    public String getPromptText() { return promptText; }
    public String getEngine() { return engine; }
    public String getModel() { return model; }
    public int getSampleNo() { return sampleNo; }
    public String getAnswerText() { return answerText; }
    public String getMentions() { return mentions; }
    public Integer getOwnPosition() { return ownPosition; }
    public List<String> getCitedUrls() { return citedUrls == null ? List.of() : List.of(citedUrls); }
    public boolean isOwnCited() { return ownCited; }
}
