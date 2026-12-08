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

    public UsageController(LlmCallRepository calls, CurrentUser currentUser) {
        this.calls = calls;
        this.currentUser = currentUser;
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
