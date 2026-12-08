package com.seogeo.geo;

import com.seogeo.auth.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
public class GeoController {

    private final GeoService geo;
    private final CurrentUser currentUser;
    private final JsonMapper json;

    public GeoController(GeoService geo, CurrentUser currentUser, JsonMapper json) {
        this.geo = geo;
        this.currentUser = currentUser;
        this.json = json;
    }

    public record PromptRequest(@NotBlank @Size(max = 500) String text) {
    }

    public record PromptUpdate(@Size(max = 500) String text, boolean active) {
    }

    public record PromptResponse(UUID id, String text, String intent, String source, boolean active, Instant createdAt) {
        static PromptResponse from(GeoPrompt p) {
            return new PromptResponse(p.getId(), p.getText(), p.getIntent(), p.getSource(), p.isActive(), p.getCreatedAt());
        }
    }

    public record BrandRequest(@NotBlank @Size(max = 200) String name, @Size(max = 20) List<@Size(max = 200) String> aliases,
                               @Size(max = 255) String domain) {
    }

    public record BrandResponse(UUID id, String name, List<String> aliases, String domain, boolean own) {
        static BrandResponse from(GeoBrand b) {
            return new BrandResponse(b.getId(), b.getName(), b.getAliases(), b.getDomain(), b.isOwn());
        }
    }

    public record SettingsRequest(boolean enabled, int samplesPerPrompt) {
    }

    public record RunResponse(UUID id, GeoRun.Status status, GeoRun.Trigger trigger, List<String> engines, int samples,
                              int plannedAnswers, int answers, int failedAnswers, BigDecimal mentionRate,
                              BigDecimal shareOfVoice, BigDecimal avgPosition, String error, Instant createdAt,
                              Instant finishedAt, GeoMetrics.Summary summary) {
    }

    public record AnswerResponse(UUID id, UUID promptId, String prompt, String engine, String model, int sample,
                                 String answer, List<MentionDetector.Mention> mentions, Integer ownPosition,
                                 List<String> citedUrls, boolean ownCited) {
    }

    // prompts

    @GetMapping("/api/sites/{siteId}/geo/prompts")
    public List<PromptResponse> prompts(@PathVariable UUID siteId) {
        return geo.listPrompts(currentUser.tenantId(), siteId).stream().map(PromptResponse::from).toList();
    }

    @PostMapping("/api/sites/{siteId}/geo/prompts")
    @ResponseStatus(HttpStatus.CREATED)
    public PromptResponse addPrompt(@PathVariable UUID siteId, @Valid @RequestBody PromptRequest req) {
        return PromptResponse.from(geo.addPrompt(currentUser.tenantId(), siteId, req.text()));
    }

    @PostMapping("/api/sites/{siteId}/geo/prompts/suggest")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PromptResponse> suggest(@PathVariable UUID siteId) {
        return geo.suggestPrompts(currentUser.tenantId(), siteId).stream().map(PromptResponse::from).toList();
    }

    @PutMapping("/api/geo/prompts/{id}")
    public PromptResponse updatePrompt(@PathVariable UUID id, @Valid @RequestBody PromptUpdate req) {
        return PromptResponse.from(geo.updatePrompt(currentUser.tenantId(), id, req.text(), req.active()));
    }

    @DeleteMapping("/api/geo/prompts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePrompt(@PathVariable UUID id) {
        geo.deletePrompt(currentUser.tenantId(), id);
    }

    // brands

    @GetMapping("/api/sites/{siteId}/geo/brands")
    public List<BrandResponse> brands(@PathVariable UUID siteId) {
        return geo.listBrands(currentUser.tenantId(), siteId).stream().map(BrandResponse::from).toList();
    }

    @PostMapping("/api/sites/{siteId}/geo/brands")
    @ResponseStatus(HttpStatus.CREATED)
    public BrandResponse addCompetitor(@PathVariable UUID siteId, @Valid @RequestBody BrandRequest req) {
        return BrandResponse.from(geo.addCompetitor(currentUser.tenantId(), siteId, req.name(), req.aliases(), req.domain()));
    }

    @PutMapping("/api/geo/brands/{id}")
    public BrandResponse updateBrand(@PathVariable UUID id, @Valid @RequestBody BrandRequest req) {
        return BrandResponse.from(geo.updateBrand(currentUser.tenantId(), id, req.name(), req.aliases(), req.domain()));
    }

    @DeleteMapping("/api/geo/brands/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBrand(@PathVariable UUID id) {
        geo.deleteBrand(currentUser.tenantId(), id);
    }

    // settings and runs

    @PutMapping("/api/sites/{siteId}/geo/settings")
    public SettingsRequest settings(@PathVariable UUID siteId, @RequestBody SettingsRequest req) {
        var site = geo.updateSettings(currentUser.tenantId(), siteId, req.enabled(), req.samplesPerPrompt());
        return new SettingsRequest(site.isGeoEnabled(), site.getGeoSamples());
    }

    @PostMapping("/api/sites/{siteId}/geo/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunResponse startRun(@PathVariable UUID siteId) {
        return response(geo.startRun(currentUser.tenantId(), siteId, GeoRun.Trigger.MANUAL), false);
    }

    /** Run history, newest first: the visibility trend over time. */
    @GetMapping("/api/sites/{siteId}/geo/runs")
    public List<RunResponse> runs(@PathVariable UUID siteId) {
        return geo.listRuns(currentUser.tenantId(), siteId).stream().map(r -> response(r, false)).toList();
    }

    @GetMapping("/api/geo/runs/{id}")
    public RunResponse run(@PathVariable UUID id) {
        return response(geo.getRun(currentUser.tenantId(), id), true);
    }

    @GetMapping("/api/geo/runs/{id}/answers")
    public List<AnswerResponse> answers(@PathVariable UUID id) {
        return geo.answers(currentUser.tenantId(), id).stream().map(a -> new AnswerResponse(a.getId(), a.getPromptId(),
                a.getPromptText(), a.getEngine(), a.getModel(), a.getSampleNo(), a.getAnswerText(),
                json.readValue(a.getMentions(), new TypeReference<List<MentionDetector.Mention>>() {
                }), a.getOwnPosition(), a.getCitedUrls(), a.isOwnCited())).toList();
    }

    private RunResponse response(GeoRun r, boolean withSummary) {
        return new RunResponse(r.getId(), r.getStatus(), r.getTrigger(), r.getEngines(), r.getSamples(),
                r.getPlannedAnswers(), r.getAnswers(), r.getFailedAnswers(), r.getMentionRate(), r.getShareOfVoice(),
                r.getAvgPosition(), r.getError(), r.getCreatedAt(), r.getFinishedAt(),
                withSummary ? geo.parseSummary(r) : null);
    }
}
