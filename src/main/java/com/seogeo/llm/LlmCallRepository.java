package com.seogeo.llm;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface LlmCallRepository extends JpaRepository<LlmCall, UUID> {

    @Query("select coalesce(sum(c.costUsd), 0) from LlmCall c where c.tenantId = :tenantId and c.createdAt >= :since")
    BigDecimal costSince(UUID tenantId, Instant since);

    @Query("select coalesce(sum(c.costUsd), 0) from LlmCall c where c.createdAt >= :since")
    BigDecimal totalCostSince(Instant since);

    interface UsageRow {
        String getPurpose();
        String getModel();
        long getCalls();
        long getFailed();
        long getInputTokens();
        long getOutputTokens();
        BigDecimal getCostUsd();
    }

    @Query("""
            select c.purpose as purpose, c.model as model, count(c) as calls,
                   sum(case when c.status <> 'OK' then 1 else 0 end) as failed,
                   coalesce(sum(c.inputTokens), 0) as inputTokens,
                   coalesce(sum(c.outputTokens), 0) as outputTokens,
                   coalesce(sum(c.costUsd), 0) as costUsd
              from LlmCall c
             where c.tenantId = :tenantId and c.createdAt >= :since
             group by c.purpose, c.model
             order by c.purpose, c.model""")
    List<UsageRow> usageSince(UUID tenantId, Instant since);

    interface DailyRow {
        java.time.LocalDate getDay();
        long getCalls();
        BigDecimal getCostUsd();
    }

    @Query(value = """
            select cast(created_at at time zone 'UTC' as date) as day, count(*) as calls,
                   coalesce(sum(cost_usd), 0) as costUsd
              from llm_calls
             where tenant_id = :tenantId and created_at >= :since
             group by 1 order by 1""", nativeQuery = true)
    List<DailyRow> dailySince(UUID tenantId, Instant since);
}
