package com.seogeo.content;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One page we are creating or improving, through its whole lifecycle. Versions hold the text. */
@Entity
@Table(name = "content_items")
public class ContentItem {

    @Id
    private UUID id;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "site_id", nullable = false)
    private UUID siteId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContentType type;
    @Column(name = "target_keyword", nullable = false)
    private String targetKeyword;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "secondary_keywords", nullable = false)
    private String[] secondaryKeywords;
    @Column(name = "target_url")
    private String targetUrl;
    private String brief;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContentStatus status;
    @Column(name = "current_version", nullable = false)
    private int currentVersion;
    @Column(name = "brand_profile_id")
    private UUID brandProfileId;
    @Column(name = "pending_feedback")
    private String pendingFeedback;
    @Column(name = "review_note")
    private String reviewNote;
    @Column(name = "remote_post_id")
    private Long remotePostId;
    @Column(name = "published_url")
    private String publishedUrl;
    @Column(name = "published_at")
    private Instant publishedAt;
    private String error;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ContentItem() {
    }

    public ContentItem(UUID tenantId, UUID siteId, ContentType type, String targetKeyword,
                       List<String> secondaryKeywords, String targetUrl, String brief) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.siteId = siteId;
        this.type = type;
        this.targetKeyword = targetKeyword;
        this.secondaryKeywords = secondaryKeywords.toArray(String[]::new);
        this.targetUrl = targetUrl;
        this.brief = brief;
        this.status = ContentStatus.QUEUED;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    void requireStatus(Set<ContentStatus> allowed, String action) {
        if (!allowed.contains(status)) {
            throw new com.seogeo.common.ConflictException("Cannot " + action + " content in status " + status);
        }
    }

    private void moveTo(ContentStatus next) {
        status = next;
        updatedAt = Instant.now();
    }

    void startGenerating() {
        error = null;
        moveTo(ContentStatus.GENERATING);
    }

    void newVersion(int version, UUID brandProfileId, boolean autoApproved) {
        this.currentVersion = version;
        this.brandProfileId = brandProfileId;
        this.pendingFeedback = null;
        moveTo(autoApproved ? ContentStatus.APPROVED : ContentStatus.NEEDS_REVIEW);
    }

    void userEdited(int version) {
        this.currentVersion = version;
        moveTo(ContentStatus.NEEDS_REVIEW);
    }

    void approve(String note) {
        reviewNote = note;
        moveTo(ContentStatus.APPROVED);
    }

    void reject(String note) {
        reviewNote = note;
        moveTo(ContentStatus.REJECTED);
    }

    void requestRevision(String feedback) {
        pendingFeedback = feedback;
        moveTo(ContentStatus.QUEUED);
    }

    void startPublishing() {
        error = null;
        moveTo(ContentStatus.PUBLISHING);
    }

    void published(long remoteId, String url) {
        remotePostId = remoteId;
        publishedUrl = url;
        publishedAt = Instant.now();
        moveTo(ContentStatus.PUBLISHED);
    }

    /** Publishing failed for good: back to APPROVED so it can be retried after fixing the connection. */
    void publishFailed(String message) {
        error = message;
        moveTo(ContentStatus.APPROVED);
    }

    void fail(String message) {
        error = message;
        moveTo(ContentStatus.FAILED);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getSiteId() { return siteId; }
    public ContentType getType() { return type; }
    public String getTargetKeyword() { return targetKeyword; }
    public List<String> getSecondaryKeywords() { return secondaryKeywords == null ? List.of() : List.of(secondaryKeywords); }
    public String getTargetUrl() { return targetUrl; }
    public String getBrief() { return brief; }
    public ContentStatus getStatus() { return status; }
    public int getCurrentVersion() { return currentVersion; }
    public UUID getBrandProfileId() { return brandProfileId; }
    public String getPendingFeedback() { return pendingFeedback; }
    public String getReviewNote() { return reviewNote; }
    public Long getRemotePostId() { return remotePostId; }
    public String getPublishedUrl() { return publishedUrl; }
    public Instant getPublishedAt() { return publishedAt; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
