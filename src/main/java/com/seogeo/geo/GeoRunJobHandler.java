package com.seogeo.geo;

import com.seogeo.jobs.ClaimedJob;
import com.seogeo.jobs.JobHandler;
import com.seogeo.jobs.JobQueue;
import com.seogeo.llm.BudgetExceededException;
import com.seogeo.llm.LlmException;
import com.seogeo.llm.LlmResponse;
import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Asks every active prompt on every engine N times and stores each answer as it arrives.
 * Resumable: after a crash the retried job skips slots that already have an answer, so nothing is paid twice.
 * Stops cleanly at the tenant's daily LLM budget and reports a PARTIAL run.
 */
@Component
public class GeoRunJobHandler implements JobHandler {

    public static final String TYPE = "geo_run";
    private static final Logger log = LoggerFactory.getLogger(GeoRunJobHandler.class);

    record Payload(String runId) {
    }

    private final JobQueue queue;
    private final GeoRunRepository runs;
    private final GeoPromptRepository prompts;
    private final GeoBrandRepository brands;
    private final GeoAnswerRepository answers;
    private final SiteRepository sites;
    private final List<AnswerEngine> engines;
    private final JsonMapper json;
    private final TransactionTemplate tx;
    private final GeoProperties props;

    public GeoRunJobHandler(JobQueue queue, GeoRunRepository runs, GeoPromptRepository prompts,
                            GeoBrandRepository brands, GeoAnswerRepository answers, SiteRepository sites,
                            List<AnswerEngine> engines, JsonMapper json, TransactionTemplate tx,
                            GeoProperties props) {
        this.queue = queue;
        this.runs = runs;
        this.prompts = prompts;
        this.brands = brands;
        this.answers = answers;
        this.sites = sites;
        this.engines = engines;
        this.json = json;
        this.tx = tx;
        this.props = props;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void handle(ClaimedJob job) {
        UUID runId = UUID.fromString(queue.readPayload(job, Payload.class).runId());
        GeoRun run = tx.execute(s -> {
            GeoRun r = runs.findById(runId).orElseThrow();
            r.start();
            return r;
        });
        Site site = sites.findByIdAndTenantId(run.getSiteId(), run.getTenantId()).orElseThrow();
        List<GeoPrompt> active = prompts.findAllByTenantIdAndSiteIdAndActiveTrueOrderByCreatedAt(
                run.getTenantId(), site.getId());
        List<GeoBrand> tracked = brands.findAllByTenantIdAndSiteIdOrderByOwnDescNameAsc(run.getTenantId(), site.getId());
        List<AnswerEngine> selected = engines.stream().filter(e -> run.getEngines().contains(e.name())).toList();

        Set<String> done = new HashSet<>();
        answers.findAllByRunIdOrderByPromptTextAscEngineAscSampleNoAsc(runId)
                .forEach(a -> done.add(slot(a.getPromptId(), a.getEngine(), a.getSampleNo())));

        record Slot(GeoPrompt prompt, AnswerEngine engine, int sample) {
        }
        List<Slot> todo = new java.util.ArrayList<>();
        for (GeoPrompt prompt : active) {
            for (AnswerEngine engine : selected) {
                for (int sample = 1; sample <= run.getSamples(); sample++) {
                    if (!done.contains(slot(prompt.getId(), engine.name(), sample))) {
                        todo.add(new Slot(prompt, engine, sample));
                    }
                }
            }
        }

        var failedCount = new java.util.concurrent.atomic.AtomicInteger();
        var stop = new java.util.concurrent.atomic.AtomicReference<String>();
        // Answers are independent, so a few run in parallel: a 30-answer run takes ~20 s instead of ~75 s.
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(props.concurrency(),
                Thread.ofVirtual().name("geo-run-", 0).factory())) {
            for (Slot s : todo) {
                pool.submit(() -> {
                    if (stop.get() != null) {
                        return;
                    }
                    queue.touch(job.id());
                    LlmResponse r;
                    try {
                        r = s.engine().ask(run.getTenantId(), s.prompt().getText());
                    } catch (BudgetExceededException e) {
                        stop.compareAndSet(null, e.getMessage());
                        return;
                    } catch (LlmException e) {
                        failedCount.incrementAndGet();
                        log.warn("GEO run {}: {} failed on '{}': {}", runId, s.engine().name(), s.prompt().getText(),
                                e.getMessage());
                        return;
                    }
                    MentionDetector.Analysis a = MentionDetector.analyze(r.content(), tracked, site.getHost());
                    try {
                        answers.save(new GeoAnswer(run, s.prompt(), s.engine().name(), r.model(), s.sample(),
                                r.content(), json.writeValueAsString(a.mentions()), a.ownPosition(), a.citedUrls(),
                                a.ownCited()));
                    } catch (DataIntegrityViolationException duplicate) {
                        // Another worker already stored this slot.
                    }
                });
            }
        } // close() waits for every submitted answer
        int failed = failedCount.get();
        String stopReason = stop.get();
        finish(runId, tracked, failed, stopReason);
    }

    /** Summary is always computed from the stored answers, including those from earlier attempts. */
    private void finish(UUID runId, List<GeoBrand> tracked, int failed, String stopReason) {
        List<GeoMetrics.AnswerFacts> facts = answers.findAllByRunIdOrderByPromptTextAscEngineAscSampleNoAsc(runId)
                .stream().map(a -> new GeoMetrics.AnswerFacts(a.getPromptId(), a.getPromptText(), a.getEngine(),
                        json.readValue(a.getMentions(), new TypeReference<List<MentionDetector.Mention>>() {
                        }), a.isOwnCited()))
                .toList();
        List<GeoAnswer> stored = answers.findAllByRunIdOrderByPromptTextAscEngineAscSampleNoAsc(runId);
        GeoMetrics.Summary summary = GeoMetrics.compute(facts, tracked).withOtherNames(CompetitorCandidates.extract(
                stored.stream().map(GeoAnswer::getAnswerText).toList(), tracked,
                stored.stream().map(GeoAnswer::getPromptText).distinct().toList(), 8));
        tx.executeWithoutResult(s -> runs.findById(runId).orElseThrow()
                .finish(summary, json.writeValueAsString(summary), failed, stopReason));
        log.info("GEO run {} finished: {} answers, own mention rate {}, share of voice {}{}", runId,
                summary.answers(), summary.own().mentionRate(), summary.shareOfVoice(),
                stopReason == null ? "" : " (stopped: " + stopReason + ")");
    }

    private static String slot(UUID promptId, String engine, int sample) {
        return promptId + "|" + engine + "|" + sample;
    }
}
