package com.seogeo.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "audit_issues")
public class AuditIssue {

    @Id
    private UUID id;
    @Column(name = "audit_id", nullable = false)
    private UUID auditId;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IssueType code;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IssueCategory category;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Severity severity;
    @Column(name = "affected_count", nullable = false)
    private int affectedCount;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "sample_urls", nullable = false)
    private String[] sampleUrls;
    private String detail;

    protected AuditIssue() {
    }

    public AuditIssue(Audit audit, AuditOutcome.Finding f) {
        this.id = UUID.randomUUID();
        this.auditId = audit.getId();
        this.tenantId = audit.getTenantId();
        this.code = f.type();
        this.category = f.type().category;
        this.severity = f.type().severity;
        this.affectedCount = f.affected();
        this.sampleUrls = f.samples().toArray(String[]::new);
        this.detail = f.detail();
    }

    public UUID getId() { return id; }
    public IssueType getCode() { return code; }
    public IssueCategory getCategory() { return category; }
    public Severity getSeverity() { return severity; }
    public int getAffectedCount() { return affectedCount; }
    public List<String> getSampleUrls() { return sampleUrls == null ? List.of() : List.of(sampleUrls); }
    public String getDetail() { return detail; }
}
