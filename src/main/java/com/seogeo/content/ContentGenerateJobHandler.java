package com.seogeo.content;

import com.seogeo.jobs.ClaimedJob;
import com.seogeo.jobs.JobHandler;
import com.seogeo.jobs.JobQueue;
import com.seogeo.jobs.PermanentJobFailure;
import com.seogeo.llm.LlmException;
import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

@Component
public class ContentGenerateJobHandler implements JobHandler {

    public static final String TYPE = "content_generate";
    private static final Logger log = LoggerFactory.getLogger(ContentGenerateJobHandler.class);

    record Payload(String contentItemId) {
    }

    private final JobQueue queue;
    private final ContentItemRepository items;
    private final ContentVersionRepository versions;
    private final SiteRepository sites;
    private final ContentContextLoader contextLoader;
    private final ContentPipeline pipeline;
    private final ContentService service;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    public ContentGenerateJobHandler(JobQueue queue, ContentItemRepository items, ContentVersionRepository versions,
                                     SiteRepository sites, ContentContextLoader contextLoader,
                                     ContentPipeline pipeline, ContentService service, JsonMapper json,
                                     TransactionTemplate tx) {
        this.queue = queue;
        this.items = items;
        this.versions = versions;
        this.sites = sites;
        this.contextLoader = contextLoader;
        this.pipeline = pipeline;
        this.service = service;
        this.json = json;
        this.tx = tx;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void handle(ClaimedJob job) {
        UUID id = UUID.fromString(queue.readPayload(job, Payload.class).contentItemId());
        ContentItem item = tx.execute(s -> {
            ContentItem i = items.findById(id).orElseThrow();
            i.startGenerating();
            return i;
        });
        try {
            ContentContextLoader.Loaded loaded = contextLoader.load(item);
            ContentPipeline.Result result = pipeline.run(item.getTenantId(), loaded.context());

            boolean auto = Boolean.TRUE.equals(tx.execute(s -> {
                ContentItem i = items.findById(id).orElseThrow();
                Site site = sites.findByIdAndTenantId(i.getSiteId(), i.getTenantId()).orElseThrow();
                int next = i.getCurrentVersion() + 1;
                versions.save(new ContentVersion(i, next, "AI", json.writeValueAsString(result.draft()),
                        json.writeValueAsString(result.quality()), result.quality(), result.model(),
                        ContentPipeline.DRAFT_PROMPT, result.llmCalls()));
                boolean approve = ReviewPolicy.autoApprove(site.getReviewMode(), site.getSpotCheckPercent(),
                        result.quality(), i.getId());
                i.newVersion(next, loaded.brandProfile().getId(), approve);
                if (approve) {
                    service.publishIfConnected(i);
                }
                return approve;
            }));
            log.info("Content {} '{}' v{}: score {}, hard checks {}, {} LLM calls, {}", id,
                    item.getTargetKeyword(), item.getCurrentVersion() + 1, result.quality().score(),
                    result.quality().hardChecksPassed() ? "passed" : "failed", result.llmCalls(),
                    auto ? "auto-approved" : "needs review");
        } catch (RuntimeException e) {
            tx.executeWithoutResult(s -> items.findById(id).ifPresent(i -> i.fail(e.getMessage())));
            if (e instanceof LlmException le && le.isRetryable()) {
                throw e;
            }
            throw new PermanentJobFailure(e.getMessage(), e);
        }
    }
}
