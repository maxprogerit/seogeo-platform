package com.seogeo.content;

import com.seogeo.brand.BrandProfileService;
import com.seogeo.cms.CmsService;
import com.seogeo.common.ConflictException;
import com.seogeo.common.NotFoundException;
import com.seogeo.jobs.JobQueue;
import com.seogeo.site.Site;
import com.seogeo.site.SiteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.seogeo.content.ContentStatus.APPROVED;
import static com.seogeo.content.ContentStatus.FAILED;
import static com.seogeo.content.ContentStatus.NEEDS_REVIEW;
import static com.seogeo.content.ContentStatus.REJECTED;

/** Content lifecycle: create -> generate -> review -> approve -> publish. */
@Service
public class ContentService {

    private final ContentItemRepository items;
    private final ContentVersionRepository versions;
    private final SiteService siteService;
    private final BrandProfileService brandProfiles;
    private final CmsService cms;
    private final ContentContextLoader contextLoader;
    private final ContentPipeline pipeline;
    private final JobQueue jobQueue;
    private final JsonMapper json;

    public ContentService(ContentItemRepository items, ContentVersionRepository versions, SiteService siteService,
                          BrandProfileService brandProfiles, CmsService cms, ContentContextLoader contextLoader,
                          ContentPipeline pipeline, JobQueue jobQueue, JsonMapper json) {
        this.items = items;
        this.versions = versions;
        this.siteService = siteService;
        this.brandProfiles = brandProfiles;
        this.cms = cms;
        this.contextLoader = contextLoader;
        this.pipeline = pipeline;
        this.jobQueue = jobQueue;
        this.json = json;
    }

    @Transactional
    public ContentItem create(UUID tenantId, UUID siteId, ContentDtos.CreateRequest req) {
        Site site = siteService.get(tenantId, siteId);
        try {
            brandProfiles.current(tenantId, site.getId());
        } catch (NotFoundException e) {
            throw new ConflictException("Generate a brand profile for this site first");
        }
        if (req.type() == ContentType.OPTIMIZE_PAGE && (req.targetUrl() == null || req.targetUrl().isBlank())) {
            throw new IllegalArgumentException("targetUrl is required to optimize an existing page");
        }
        if (req.type() == ContentType.NEW_PAGE && req.targetUrl() != null) {
            throw new IllegalArgumentException("targetUrl is only used with OPTIMIZE_PAGE");
        }
        ContentItem item = items.save(new ContentItem(tenantId, site.getId(), req.type(), req.targetKeyword().trim(),
                req.secondaryKeywords() == null ? List.of() : req.secondaryKeywords(), req.targetUrl(), req.brief()));
        enqueueGeneration(item);
        return item;
    }

    @Transactional
    public ContentItem approve(UUID tenantId, UUID id, String note) {
        ContentItem item = get(tenantId, id);
        item.requireStatus(EnumSet.of(NEEDS_REVIEW), "approve");
        item.approve(note);
        publishIfConnected(item);
        return item;
    }

    @Transactional
    public ContentItem reject(UUID tenantId, UUID id, String note) {
        ContentItem item = get(tenantId, id);
        item.requireStatus(EnumSet.of(NEEDS_REVIEW, APPROVED), "reject");
        item.reject(note);
        return item;
    }

    /** Asks the AI for a new version that follows the reviewer's instructions. */
    @Transactional
    public ContentItem requestRevision(UUID tenantId, UUID id, String feedback) {
        ContentItem item = get(tenantId, id);
        item.requireStatus(EnumSet.of(NEEDS_REVIEW, APPROVED, REJECTED, FAILED), "revise");
        item.requestRevision(feedback);
        enqueueGeneration(item);
        return item;
    }

    /** A human edit becomes a new version, re-checked without any LLM call, and waits for approval. */
    @Transactional
    public ContentItem edit(UUID tenantId, UUID id, ContentDraft draft) {
        ContentItem item = get(tenantId, id);
        item.requireStatus(EnumSet.of(NEEDS_REVIEW, APPROVED, REJECTED), "edit");
        ContentContext ctx = contextLoader.load(item).context();
        ContentDraft normalized = pipeline.normalize(draft, ctx);
        QualityReport quality = pipeline.checkOnly(draft, ctx);
        int next = item.getCurrentVersion() + 1;
        versions.save(new ContentVersion(item, next, "USER", json.writeValueAsString(normalized),
                json.writeValueAsString(quality), quality, null, null, 0));
        item.userEdited(next);
        return item;
    }

    @Transactional
    public ContentItem publish(UUID tenantId, UUID id) {
        ContentItem item = get(tenantId, id);
        item.requireStatus(EnumSet.of(APPROVED), "publish");
        if (!publishIfConnected(item)) {
            throw new ConflictException("Connect a CMS to this site first");
        }
        return item;
    }

    /** Must run inside the caller's transaction so the status change and the job commit together. */
    boolean publishIfConnected(ContentItem item) {
        if (cms.find(item.getTenantId(), item.getSiteId()).isEmpty()) {
            return false;
        }
        item.startPublishing();
        jobQueue.enqueue(ContentPublishJobHandler.TYPE, item.getTenantId(),
                Map.of("contentItemId", item.getId().toString()));
        return true;
    }

    private void enqueueGeneration(ContentItem item) {
        jobQueue.enqueue(ContentGenerateJobHandler.TYPE, item.getTenantId(),
                Map.of("contentItemId", item.getId().toString()));
    }

    @Transactional(readOnly = true)
    public ContentItem get(UUID tenantId, UUID id) {
        return items.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Content not found"));
    }

    @Transactional(readOnly = true)
    public List<ContentItem> list(UUID tenantId, UUID siteId, ContentStatus status) {
        siteService.get(tenantId, siteId);
        return status == null ? items.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, siteId)
                : items.findAllByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(tenantId, siteId, status);
    }

    @Transactional(readOnly = true)
    public ContentVersion currentVersion(ContentItem item) {
        return item.getCurrentVersion() == 0 ? null
                : versions.findByContentItemIdAndVersion(item.getId(), item.getCurrentVersion()).orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<ContentVersion> versions(UUID tenantId, UUID id) {
        get(tenantId, id);
        return versions.findAllByContentItemIdAndTenantIdOrderByVersionDesc(id, tenantId);
    }

    public ContentDraft parseDraft(ContentVersion v) {
        return json.readValue(v.getDraft(), ContentDraft.class);
    }

    public QualityReport parseQuality(ContentVersion v) {
        return json.readValue(v.getQuality(), QualityReport.class);
    }
}
