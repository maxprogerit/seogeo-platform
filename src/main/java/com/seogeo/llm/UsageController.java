package com.seogeo.llm;

import com.seogeo.auth.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** LLM usage and cost for the caller's workspace. */
@RestController
public class UsageController {

    private final LlmCallRepository calls;
    private final CurrentUser currentUser;
    private final LlmProperties props;

    public UsageController(LlmCallRepository calls, CurrentUser currentUser, LlmProperties props) {
        this.calls = calls;
        this.currentUser = currentUser;
        this.props = props;
    }

    public record DailyUsage(java.time.LocalDate day, long calls, BigDecimal costUsd) {
    }

    /** Cost per UTC day, with days without calls filled in as zero so charts have a continuous axis. */
    @GetMapping("/api/usage/llm/daily")
    public Map<String, Object> daily(@RequestParam(defaultValue = "30") int days) {
        int d = Math.clamp(days, 1, 365);
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
        java.time.LocalDate first = today.minusDays(d - 1L);
        Map<java.time.LocalDate, DailyUsage> byDay = new java.util.HashMap<>();
        calls.dailySince(currentUser.tenantId(), first.atStartOfDay().toInstant(java.time.ZoneOffset.UTC))
                .forEach(r -> byDay.put(r.getDay(), new DailyUsage(r.getDay(), r.getCalls(), r.getCostUsd())));
        List<DailyUsage> series = first.datesUntil(today.plusDays(1))
                .map(day -> byDay.getOrDefault(day, new DailyUsage(day, 0, BigDecimal.ZERO))).toList();
        BigDecimal todayCost = series.getLast().costUsd();
        return Map.of("days", series, "dailyBudgetUsd", props.dailyBudgetUsdPerTenant(), "todayCostUsd", todayCost);
    }

    public record UsageLine(String purpose, String model, long calls, long failed, long inputTokens,
                            long outputTokens, BigDecimal costUsd) {
    }

    @GetMapping("/api/usage/llm")
    public Map<String, Object> usage(@RequestParam(defaultValue = "30") int days) {
        Instant since = Instant.now().minus(Duration.ofDays(Math.clamp(days, 1, 365)));
        List<UsageLine> lines = calls.usageSince(currentUser.tenantId(), since).stream()
                .map(r -> new UsageLine(r.getPurpose(), r.getModel(), r.getCalls(), r.getFailed(),
                        r.getInputTokens(), r.getOutputTokens(), r.getCostUsd()))
                .toList();
        BigDecimal total = lines.stream().map(UsageLine::costUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
        return Map.of("days", days, "totalCostUsd", total, "lines", lines);
    }
}
