package com.seogeo.dashboard;

import com.seogeo.audit.Audit;
import com.seogeo.audit.AuditRepository;
import com.seogeo.audit.AuditStatus;
import com.seogeo.auth.CurrentUser;
import com.seogeo.brand.BrandProfile;
import com.seogeo.brand.BrandProfileRepository;
import com.seogeo.content.ContentItem;
import com.seogeo.content.ContentItemRepository;
import com.seogeo.content.ContentStatus;
import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.CrawlJobRepository;
import com.seogeo.geo.GeoPromptRepository;
import com.seogeo.geo.GeoRun;
import com.seogeo.geo.GeoRunRepository;
import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import com.seogeo.site.SiteService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read models for the dashboard: one call per screen instead of six. */
@RestController
@Transactional(readOnly = true)
public class DashboardController {

    private final SiteRepository sites;
    private final SiteService siteService;
    private final CrawlJobRepository crawls;
    private final AuditRepository audits;
    private final BrandProfileRepository profiles;
    private final ContentItemRepository content;
    private final GeoRunRepository geoRuns;
    private final GeoPromptRepository geoPrompts;
    private final CurrentUser currentUser;

    public DashboardController(SiteRepository sites, SiteService siteService, CrawlJobRepository crawls,
                               AuditRepository audits, BrandProfileRepository profiles, ContentItemRepository content,
                               GeoRunRepository geoRuns, GeoPromptRepository geoPrompts, CurrentUser currentUser) {
        this.sites = sites;
        this.siteService = siteService;
        this.crawls = crawls;
        this.audits = audits;
        this.profiles = profiles;
        this.content = content;
        this.geoRuns = geoRuns;
        this.geoPrompts = geoPrompts;
        this.currentUser = currentUser;
    }

    public record AuditScores(UUID id, Integer score, Integer technicalScore, Integer onPageScore, Integer aiScore,
                              Integer pagesAnalyzed, Instant completedAt) {
    }

    public record CrawlState(UUID id, String status, int pagesCrawled, int maxPages, Instant createdAt) {
    }

    public record GeoPoint(UUID runId, String status, Instant createdAt, int answers, BigDecimal mentionRate,
                           BigDecimal shareOfVoice, BigDecimal avgPosition) {
    }

    public record SiteOverview(UUID id, String url, String host, String name, boolean geoEnabled, int geoSamples,
                               CrawlState lastCrawl, AuditScores audit, AuditScores previousAudit,
                               String brandProfileStatus, Integer brandProfileVersion,
                               Map<ContentStatus, Integer> content, int activePrompts,
                               List<GeoPoint> geoTrend) {
    }

    @GetMapping("/api/dashboard")
    public List<SiteOverview> all() {
        UUID tenantId = currentUser.tenantId();
        return sites.findAllByTenantIdOrderByCreatedAtDesc(tenantId).stream().map(s -> overview(tenantId, s)).toList();
    }

    @GetMapping("/api/sites/{siteId}/overview")
    public SiteOverview one(@PathVariable UUID siteId) {
        UUID tenantId = currentUser.tenantId();
        return overview(tenantId, siteService.get(tenantId, siteId));
    }

    private SiteOverview overview(UUID tenantId, Site s) {
        CrawlJob crawl = crawls.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, s.getId()).stream()
                .findFirst().orElse(null);
        List<Audit> done = audits.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, s.getId()).stream()
                .filter(a -> a.getStatus() == AuditStatus.COMPLETED).limit(2).toList();
        BrandProfile profile = profiles.findAllByTenantIdAndSiteIdOrderByVersionDesc(tenantId, s.getId()).stream()
                .findFirst().orElse(null);
        Map<ContentStatus, Integer> counts = new EnumMap<>(ContentStatus.class);
        for (ContentItem c : content.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, s.getId())) {
            counts.merge(c.getStatus(), 1, Integer::sum);
        }
        List<GeoPoint> trend = geoRuns.findAllByTenantIdAndSiteIdOrderByCreatedAtDesc(tenantId, s.getId()).stream()
                .filter(r -> r.getStatus() == GeoRun.Status.COMPLETED || r.getStatus() == GeoRun.Status.PARTIAL)
                .limit(26)
                .map(r -> new GeoPoint(r.getId(), r.getStatus().name(), r.getCreatedAt(), r.getAnswers(),
                        r.getMentionRate(), r.getShareOfVoice(), r.getAvgPosition()))
                .toList().reversed();
        return new SiteOverview(s.getId(), s.getUrl(), s.getHost(), s.getName(), s.isGeoEnabled(), s.getGeoSamples(),
                crawl == null ? null : new CrawlState(crawl.getId(), crawl.getStatus().name(), crawl.getPagesCrawled(),
                        crawl.getMaxPages(), crawl.getCreatedAt()),
                done.isEmpty() ? null : scores(done.get(0)), done.size() < 2 ? null : scores(done.get(1)),
                profile == null ? null : profile.getStatus().name(), profile == null ? null : profile.getVersion(),
                counts, (int) geoPrompts.countByTenantIdAndSiteIdAndActiveTrue(tenantId, s.getId()), trend);
    }

    private static AuditScores scores(Audit a) {
        return new AuditScores(a.getId(), a.getScore(), a.getTechnicalScore(), a.getOnPageScore(), a.getAiScore(),
                a.getPagesAnalyzed(), a.getCompletedAt());
    }
}
