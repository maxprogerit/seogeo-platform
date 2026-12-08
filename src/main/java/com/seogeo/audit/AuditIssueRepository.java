package com.seogeo.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface AuditIssueRepository extends JpaRepository<AuditIssue, UUID> {

    List<AuditIssue> findAllByAuditIdAndTenantId(UUID auditId, UUID tenantId);

    @Modifying
    @Query("delete from AuditIssue i where i.auditId = :auditId")
    void deleteAllByAuditId(UUID auditId);
}
