package com.seogeo.geo;

import com.seogeo.brand.BrandProfileData;
import com.seogeo.brand.BrandProfileService;
import com.seogeo.common.ConflictException;
import com.seogeo.common.NotFoundException;
import com.seogeo.jobs.JobQueue;
import com.seogeo.llm.LlmGateway;
import com.seogeo.llm.LlmRequest;
import com.seogeo.llm.PromptTemplates;
import com.seogeo.site.Site;
import com.seogeo.site.SiteService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class GeoService {

    static final String SUGGEST_PROMPT = "geo-prompts/v1";
    static final int SUGGEST_COUNT = 10;

    private final GeoPromptRepository prompts;
    private final GeoBrandRepository brands;
    private final GeoRunRepository runs;
    private final GeoAnswerRepository answers;
    private final SiteService siteService;
    private final BrandProfileService brandProfiles;
    private final List<AnswerEngine> engines;
    private final GeoProperties props;
    private final JobQueue jobQueue;
    private final LlmGateway llm;
    private final PromptTemplates templates;
    private final JsonMapper json;

    public GeoService(GeoPromptRepository prompts, GeoBrandRepository brands, GeoRunRepository runs,
                      GeoAnswerRepository answers, SiteService siteService, BrandProfileService brandProfiles,
                      List<AnswerEngine> engines, GeoProperties props, JobQueue jobQueue, LlmGateway llm,
                      PromptTemplates templates, JsonMapper json) {
        this.prompts = prompts;
        this.brands = brands;
        this.runs = runs;
        this.answers = answers;
        this.siteService = siteService;
        this.brandProfiles = brandProfiles;
        this.engines = engines;
        this.props = props;
        this.jobQueue = jobQueue;
        this.llm = llm;
        this.templates = templates;
        this.json = json;
    }

    // ------------------------------------------------------------------ prompts

    @Transactional
    public GeoPrompt addPrompt(UUID tenantId, UUID siteId, String text) {
        Site site = siteService.get(tenantId, siteId);
        checkPromptCap(tenantId, site.getId(), 1);
        return prompts.save(new GeoPrompt(tenantId, site.getId(), text.trim(), null, "USER"));
    }

    @Transactional
    public GeoPrompt updatePrompt(UUID tenantId, UUID id, String text, boolean active) {
        GeoPrompt p = prompts.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Prompt not found"));
        if (active && !p.isActive()) {
            checkPromptCap(tenantId, p.getSiteId(), 1);
        }
        p.update(text == null ? p.getText() : text.trim(), active);
        return p;
    }

    @Transactional
    public void deletePrompt(UUID tenantId, UUID id) {
        prompts.delete(prompts.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Prompt not found")));
    }

    @Transactional(readOnly = true)
    public List<GeoPrompt> listPrompts(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return prompts.findAllByTenantIdAndSiteIdOrderByCreatedAt(tenantId, siteId);
    }

    /** One LLM call: proposes customer questions from the brand profile; duplicates are skipped. */
    @Transactional
    public List<GeoPrompt> suggestPrompts(UUID tenantId, UUID siteId) {
        Site site = siteService.get(tenantId, siteId);
        BrandProfileData brand = currentBrand(tenantId, site.getId());
        int room = props.maxActivePrompts() - (int) prompts.countByTenantIdAndSiteIdAndActiveTrue(tenantId, site.getId());
        if (room <= 0) {
            throw new ConflictException("This site already has the maximum of " + props.maxActivePrompts()
                    + " active prompts");
        }
        String system = templates.render(SUGGEST_PROMPT, Map.of("count", String.valueOf(Math.min(SUGGEST_COUNT, room)),
                "language", brand.language()));
        var response = llm.complete(LlmRequest.structured(tenantId, "geo_prompt_suggest", SUGGEST_PROMPT, system,
                List.of(LlmRequest.Message.user("<brand_profile>\n" + json.writeValueAsString(brand)
                        + "\n</brand_profile>")), "geo_prompts", schema()));
        record Suggested(String text, String intent) {
        }
        record Suggestions(List<Suggested> prompts) {
        }
        Suggestions s = json.readValue(response.content(), Suggestions.class);

        Set<String> existing = prompts.findAllByTenantIdAndSiteIdOrderByCreatedAt(tenantId, site.getId()).stream()
                .map(p -> p.getText().toLowerCase(Locale.ROOT).trim()).collect(Collectors.toSet());
        String ownName = MentionDetector.stripLegalSuffix(brand.businessName()).toLowerCase(Locale.ROOT);
        List<GeoPrompt> saved = new ArrayList<>();
        for (Suggested sp : s.prompts()) {
            String text = sp.text().trim();
            String key = text.toLowerCase(Locale.ROOT);
            // A prompt naming the business would measure nothing.
            if (text.isEmpty() || existing.contains(key) || key.contains(ownName) || saved.size() >= room) {
                continue;
            }
            existing.add(key);
            saved.add(prompts.save(new GeoPrompt(tenantId, site.getId(), text, sp.intent(), "AI")));
        }
        return saved;
    }

    private void checkPromptCap(UUID tenantId, UUID siteId, int adding) {
        if (prompts.countByTenantIdAndSiteIdAndActiveTrue(tenantId, siteId) + adding > props.maxActivePrompts()) {
            throw new ConflictException("At most " + props.maxActivePrompts() + " active prompts per site");
        }
    }

    // ------------------------------------------------------------------ brands

    @Transactional(readOnly = true)
    public List<GeoBrand> listBrands(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return brands.findAllByTenantIdAndSiteIdOrderByOwnDescNameAsc(tenantId, siteId);
    }

    @Transactional
    public GeoBrand addCompetitor(UUID tenantId, UUID siteId, String name, List<String> aliases, String domain) {
        Site site = siteService.get(tenantId, siteId);
        return brands.save(new GeoBrand(tenantId, site.getId(), name.trim(), clean(aliases), blankToNull(domain), false));
    }

    @Transactional
    public GeoBrand updateBrand(UUID tenantId, UUID id, String name, List<String> aliases, String domain) {
        GeoBrand b = brands.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Brand not found"));
        b.update(name.trim(), clean(aliases), blankToNull(domain));
        return b;
    }

    @Transactional
    public void deleteBrand(UUID tenantId, UUID id) {
        GeoBrand b = brands.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Brand not found"));
        if (b.isOwn()) {
            throw new ConflictException("The site's own brand cannot be removed; edit its aliases instead");
        }
        brands.delete(b);
    }

    /** Creates the own brand (and competitors named on the site) from the brand profile on first use. */
    GeoBrand ensureOwnBrand(UUID tenantId, Site site) {
        return brands.findBySiteIdAndOwnTrue(site.getId()).orElseGet(() -> {
            BrandProfileData brand = currentBrand(tenantId, site.getId());
            String domain = site.getHost().startsWith("www.") ? site.getHost().substring(4) : site.getHost();
            for (String competitor : brand.competitorsMentioned()) {
                brands.save(new GeoBrand(tenantId, site.getId(), competitor, List.of(), null, false));
            }
            return brands.save(new GeoBrand(tenantId, site.getId(), brand.businessName(), List.of(), domain, true));
        });
    }

    // ------------------------------------------------------------------ runs

    @Transactional
    public Site updateSettings(UUID tenantId, UUID siteId, boolean enabled, int samples) {
        if (samples < 1 || samples > props.maxSamples()) {
            throw new IllegalArgumentException("samplesPerPrompt must be 1-" + props.maxSamples());
        }
        Site site = siteService.get(tenantId, siteId);
        site.updateGeoSettings(enabled, samples);
        return site;
    }

    @Transactional
    public GeoRun startRun(UUID tenantId, UUID siteId, GeoRun.Trigger trigger) {
        Site site = siteService.get(tenantId, siteId);
        int active = (int) prompts.countByTenantIdAndSiteIdAndActiveTrue(tenantId, site.getId());
        if (active == 0) {
            throw new ConflictException("Add at least one active prompt first");
        }
        if (runs.existsBySiteIdAndStatusIn(site.getId(), EnumSet.of(GeoRun.Status.QUEUED, GeoRun.Status.RUNNING))) {
            throw new ConflictException("A tracking run is already in progress for this site");
        }
        ensureOwnBrand(tenantId, site);
        List<String> engineNames = engines.stream().map(AnswerEngine::name).sorted().toList();
        GeoRun run = runs.save(new GeoRun(tenantId, site.getId(), trigger, engineNames, site.getGeoSamples(),
                active * engineNames.size() * site.getGeoSamples()));
        jobQueue.enqueue(GeoRunJobHandler.TYPE, tenantId, Map.of("runId", run.getId().toString()));
        return run;
    }

    @Transactional(readOnly = true)
    public List<GeoRun> listRuns(UUID tenantId, UUID siteId) {
        siteService.get(tenantId, siteId);
        return runs.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, siteId);
    }

    @Transactional(readOnly = true)
    public GeoRun getRun(UUID tenantId, UUID id) {
        return runs.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Run not found"));
    }

    @Transactional(readOnly = true)
    public List<GeoAnswer> answers(UUID tenantId, UUID runId) {
        getRun(tenantId, runId);
        return answers.findAllByRunIdAndTenantIdOrderByPromptTextAscEngineAscSampleNoAsc(runId, tenantId);
    }

    public GeoMetrics.Summary parseSummary(GeoRun run) {
        return run.getSummary() == null ? null : json.readValue(run.getSummary(), GeoMetrics.Summary.class);
    }

    private BrandProfileData currentBrand(UUID tenantId, UUID siteId) {
        try {
            return brandProfiles.parse(brandProfiles.current(tenantId, siteId));
        } catch (NotFoundException e) {
            throw new ConflictException("Generate a brand profile for this site first");
        }
    }

    private static List<String> clean(List<String> aliases) {
        return aliases == null ? List.of() : aliases.stream().map(String::trim).filter(a -> !a.isEmpty()).distinct().toList();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim().toLowerCase(Locale.ROOT);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> schema() {
        try {
            return json.readValue(new ClassPathResource("schemas/geo-prompts.json").getInputStream(), Map.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
