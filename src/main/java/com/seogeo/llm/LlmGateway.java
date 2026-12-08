package com.seogeo.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Single entry point for every LLM call: enforces the tenant's daily budget,
 * prices the call and records it in llm_calls, whether it succeeded or not.
 */
@Service
public class LlmGateway {

    private static final Logger log = LoggerFactory.getLogger(LlmGateway.class);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final LlmProvider provider;
    private final LlmCallRepository calls;
    private final LlmProperties props;

    public LlmGateway(LlmProvider provider, LlmCallRepository calls, LlmProperties props) {
        this.provider = provider;
        this.calls = calls;
        this.props = props;
    }

    public LlmResponse complete(LlmRequest req) {
        checkBudget(req);
        LlmResponse r;
        try {
            r = provider.complete(req);
        } catch (LlmException e) {
            calls.save(LlmCall.failure(req, provider.name(), req.model() != null ? req.model() : props.model(),
                    e.getMessage()));
            throw e;
        }
        LlmResponse priced = new LlmResponse(r.content(), r.model(), r.inputTokens(), r.outputTokens(),
                cost(r), r.latencyMs());
        calls.save(LlmCall.success(req, provider.name(), priced));
        return priced;
    }

    /** Check-then-call: concurrent jobs can overshoot by a few calls, acceptable for a safety net. */
    private void checkBudget(LlmRequest req) {
        if (req.tenantId() == null || props.dailyBudgetUsdPerTenant() == null) {
            return;
        }
        var today = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
        BigDecimal spent = calls.costSince(req.tenantId(), today);
        if (spent.compareTo(props.dailyBudgetUsdPerTenant()) >= 0) {
            throw new BudgetExceededException("Daily LLM budget of $" + props.dailyBudgetUsdPerTenant()
                    + " reached for this workspace");
        }
        if (props.globalDailyBudgetUsd() != null
                && calls.totalCostSince(today).compareTo(props.globalDailyBudgetUsd()) >= 0) {
            throw new BudgetExceededException("The platform's daily AI budget is used up; try again tomorrow");
        }
    }

    /** Price lookup by exact model id, then by the configured model (APIs often return dated ids). */
    BigDecimal cost(LlmResponse r) {
        LlmProperties.ModelPrice price = props.pricing().get(r.model());
        if (price == null) {
            price = props.pricing().entrySet().stream()
                    .filter(e -> r.model().startsWith(e.getKey()))
                    .map(java.util.Map.Entry::getValue).findFirst().orElse(null);
        }
        if (price == null) {
            log.warn("No price configured for model {}; cost not tracked", r.model());
            return null;
        }
        return price.inputPerMillion().multiply(BigDecimal.valueOf(r.inputTokens()))
                .add(price.outputPerMillion().multiply(BigDecimal.valueOf(r.outputTokens())))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
    }
}
