package com.seogeo.content;

import com.seogeo.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
public class ContentController {

    private final ContentService service;
    private final CurrentUser currentUser;

    public ContentController(ContentService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/sites/{siteId}/content")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ContentDtos.ContentResponse create(@PathVariable UUID siteId,
                                              @Valid @RequestBody ContentDtos.CreateRequest req) {
        return response(service.create(currentUser.tenantId(), siteId, req), false);
    }

    @GetMapping("/api/sites/{siteId}/content")
    public List<ContentDtos.ContentResponse> list(@PathVariable UUID siteId,
                                                  @RequestParam(required = false) ContentStatus status) {
        return service.list(currentUser.tenantId(), siteId, status).stream().map(i -> response(i, false)).toList();
    }

    @GetMapping("/api/content/{id}")
    public ContentDtos.ContentResponse get(@PathVariable UUID id) {
        return response(service.get(currentUser.tenantId(), id), true);
    }

    @GetMapping("/api/content/{id}/versions")
    public List<ContentDtos.VersionSummary> versions(@PathVariable UUID id) {
        return service.versions(currentUser.tenantId(), id).stream()
                .map(v -> new ContentDtos.VersionSummary(v.getVersion(), v.getSource(), v.getQualityScore(),
                        v.isHardChecksPassed(), v.getModel(), v.getLlmCalls(), v.getCreatedAt())).toList();
    }

    @PostMapping("/api/content/{id}/approve")
    public ContentDtos.ContentResponse approve(@PathVariable UUID id,
                                               @Valid @RequestBody(required = false) ContentDtos.NoteRequest req) {
        return response(service.approve(currentUser.tenantId(), id, req == null ? null : req.note()), false);
    }

    @PostMapping("/api/content/{id}/reject")
    public ContentDtos.ContentResponse reject(@PathVariable UUID id,
                                              @Valid @RequestBody(required = false) ContentDtos.NoteRequest req) {
        return response(service.reject(currentUser.tenantId(), id, req == null ? null : req.note()), false);
    }

    @PostMapping("/api/content/{id}/revise")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ContentDtos.ContentResponse revise(@PathVariable UUID id,
                                              @Valid @RequestBody ContentDtos.RevisionRequest req) {
        return response(service.requestRevision(currentUser.tenantId(), id, req.instructions()), false);
    }

    @PutMapping("/api/content/{id}")
    public ContentDtos.ContentResponse edit(@PathVariable UUID id, @Valid @RequestBody ContentDraft draft) {
        return response(service.edit(currentUser.tenantId(), id, draft), true);
    }

    @PostMapping("/api/content/{id}/publish")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ContentDtos.ContentResponse publish(@PathVariable UUID id) {
        return response(service.publish(currentUser.tenantId(), id), false);
    }

    private ContentDtos.ContentResponse response(ContentItem i, boolean withVersion) {
        ContentDtos.VersionResponse current = null;
        if (withVersion) {
            ContentVersion v = service.currentVersion(i);
            if (v != null) {
                current = new ContentDtos.VersionResponse(v.getVersion(), v.getSource(), v.getQualityScore(),
                        v.isHardChecksPassed(), service.parseDraft(v), service.parseQuality(v), v.getModel(),
                        v.getPromptVersion(), v.getLlmCalls(), v.getCreatedAt());
            }
        }
        return new ContentDtos.ContentResponse(i.getId(), i.getSiteId(), i.getType(), i.getTargetKeyword(),
                i.getSecondaryKeywords(), i.getTargetUrl(), i.getStatus(), i.getReviewNote(), i.getPublishedUrl(),
                i.getRemotePostId(), i.getPublishedAt(), i.getError(), i.getCreatedAt(), i.getUpdatedAt(), current);
    }
}
