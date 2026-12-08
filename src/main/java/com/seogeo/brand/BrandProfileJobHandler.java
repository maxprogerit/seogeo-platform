package com.seogeo.brand;

import com.seogeo.crawl.PageRepository;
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

import java.util.List;
import java.util.UUID;

@Component
public class BrandProfileJobHandler implements JobHandler {

    public static final String TYPE = "brand_profile";
    private static final Logger log = LoggerFactory.getLogger(BrandProfileJobHandler.class);

    record Payload(String brandProfileId) {
    }

    private final JobQueue queue;
    private final BrandProfileRepository profiles;
    private final PageRepository pages;
    private final SiteRepository sites;
    private final BrandProfileGenerator generator;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    public BrandProfileJobHandler(JobQueue queue, BrandProfileRepository profiles, PageRepository pages,
                                  SiteRepository sites, BrandProfileGenerator generator, JsonMapper json,
                                  TransactionTemplate tx) {
        this.queue = queue;
        this.profiles = profiles;
        this.pages = pages;
        this.sites = sites;
        this.generator = generator;
        this.json = json;
        this.tx = tx;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void handle(ClaimedJob job) {
        UUID id = UUID.fromString(queue.readPayload(job, Payload.class).brandProfileId());
        BrandProfile profile = tx.execute(s -> {
            BrandProfile p = profiles.findById(id).orElseThrow();
            p.start();
            return p;
        });
        try {
            Site site = sites.findByIdAndTenantId(profile.getSiteId(), profile.getTenantId()).orElseThrow();
            var crawlPages = pages.findAllByCrawlJobId(profile.getCrawlJobId());
            List<SourcePage> selected = PageSelector.select(crawlPages);
            String langHint = crawlPages.stream().filter(p -> p.getDepth() == 0)
                    .map(p -> p.getHtmlLang()).filter(l -> l != null).findFirst().orElse(null);

            BrandProfileGenerator.Result result = generator.generate(profile.getTenantId(), selected, langHint);

            tx.executeWithoutResult(s -> profiles.findById(id).orElseThrow()
                    .ready(json.writeValueAsString(result.profile()), result.warnings(), result.model()));
            log.info("Brand profile v{} for {} ready ({} pages, {} LLM calls, {} warnings)",
                    profile.getVersion(), site.getHost(), selected.size(), result.llmCalls(),
                    result.warnings().size());
        } catch (RuntimeException e) {
            tx.executeWithoutResult(s -> profiles.findById(id).ifPresent(p -> p.fail(e.getMessage())));
            boolean retryable = e instanceof LlmException le && le.isRetryable();
            if (!retryable) {
                throw new PermanentJobFailure(e.getMessage(), e);
            }
            throw e;
        }
    }
}
