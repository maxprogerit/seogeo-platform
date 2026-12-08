package com.seogeo.content;

import com.seogeo.brand.BrandProfileData;
import com.seogeo.brand.BrandProfileService;
import com.seogeo.cms.CmsConnection;
import com.seogeo.cms.CmsException;
import com.seogeo.cms.CmsService;
import com.seogeo.cms.WordPressClient;
import com.seogeo.jobs.ClaimedJob;
import com.seogeo.jobs.JobHandler;
import com.seogeo.jobs.JobQueue;
import com.seogeo.jobs.PermanentJobFailure;
import com.seogeo.site.PublishStatus;
import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import org.jsoup.nodes.Entities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sends approved content to WordPress. New pages follow the site's DRAFT/LIVE setting.
 * Optimizations of existing pages always arrive as a separate draft: we never overwrite live content.
 */
@Component
public class ContentPublishJobHandler implements JobHandler {

    public static final String TYPE = "content_publish";
    private static final Logger log = LoggerFactory.getLogger(ContentPublishJobHandler.class);
    private static final Map<String, String> FAQ_HEADING = Map.of(
            "nl", "Veelgestelde vragen", "de", "Häufige Fragen", "fr", "Questions fréquentes",
            "en", "Frequently asked questions");

    record Payload(String contentItemId) {
    }

    private final JobQueue queue;
    private final ContentItemRepository items;
    private final ContentService content;
    private final SiteRepository sites;
    private final BrandProfileService brandProfiles;
    private final CmsService cms;
    private final WordPressClient wordPress;
    private final JsonLdBuilder jsonLd;
    private final TransactionTemplate tx;

    public ContentPublishJobHandler(JobQueue queue, ContentItemRepository items, ContentService content,
                                    SiteRepository sites, BrandProfileService brandProfiles, CmsService cms,
                                    WordPressClient wordPress, JsonLdBuilder jsonLd, TransactionTemplate tx) {
        this.queue = queue;
        this.items = items;
        this.content = content;
        this.sites = sites;
        this.brandProfiles = brandProfiles;
        this.cms = cms;
        this.wordPress = wordPress;
        this.jsonLd = jsonLd;
        this.tx = tx;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void handle(ClaimedJob job) {
        UUID id = UUID.fromString(queue.readPayload(job, Payload.class).contentItemId());
        ContentItem item = items.findById(id).orElseThrow();
        try {
            Site site = sites.findByIdAndTenantId(item.getSiteId(), item.getTenantId()).orElseThrow();
            CmsConnection conn = cms.find(item.getTenantId(), site.getId())
                    .orElseThrow(() -> new CmsException("CMS connection was removed", false, null));
            ContentDraft draft = content.parseDraft(content.currentVersion(item));
            BrandProfileData brand = brandProfiles.parse(brandProfiles.get(item.getTenantId(), item.getBrandProfileId()));

            WordPressClient.Post post = wordPress.createPage(cms.credentials(conn), payload(item, site, draft, brand));
            tx.executeWithoutResult(s -> items.findById(id).orElseThrow().published(post.id(), post.link()));
            log.info("Content {} published to WordPress as post {} ({})", id, post.id(), post.status());
        } catch (CmsException e) {
            if (e.isRetryable() && !job.isLastAttempt()) {
                throw e;
            }
            tx.executeWithoutResult(s -> items.findById(id).ifPresent(i -> i.publishFailed(e.getMessage())));
            throw new PermanentJobFailure(e.getMessage(), e);
        }
    }

    Map<String, Object> payload(ContentItem item, Site site, ContentDraft d, BrandProfileData brand) {
        boolean live = item.getType() == ContentType.NEW_PAGE && site.getPublishStatus() == PublishStatus.LIVE;
        String pageUrl = site.getUrl() + d.slug() + "/";

        StringBuilder html = new StringBuilder(d.bodyHtml());
        if (!d.faq().isEmpty()) {
            html.append("\n<h2>").append(FAQ_HEADING.getOrDefault(brand.language(), FAQ_HEADING.get("en")))
                    .append("</h2>\n");
            d.faq().forEach(f -> html.append("<h3>").append(Entities.escape(f.question())).append("</h3>\n<p>")
                    .append(Entities.escape(f.answer())).append("</p>\n"));
        }

        Map<String, Object> p = new LinkedHashMap<>();
        p.put("title", d.h1());
        p.put("content", html.toString());
        p.put("status", live ? "publish" : "draft");
        p.put("slug", d.slug());
        p.put("excerpt", d.metaDescription());
        p.put("meta", Map.of(
                "seogeo_seo_title", d.title(),
                "seogeo_meta_description", d.metaDescription(),
                "seogeo_json_ld", jsonLd.build(d, brand, site.getUrl(), pageUrl)));
        return p;
    }
}
