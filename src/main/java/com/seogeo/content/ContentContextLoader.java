package com.seogeo.content;

import com.seogeo.brand.BrandProfile;
import com.seogeo.brand.BrandProfileData;
import com.seogeo.brand.BrandProfileService;
import com.seogeo.brand.SourcePage;
import com.seogeo.common.ConflictException;
import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.CrawlJobRepository;
import com.seogeo.crawl.CrawlStatus;
import com.seogeo.crawl.Page;
import com.seogeo.crawl.PageRepository;
import com.seogeo.crawl.UrlUtils;
import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Builds a {@link ContentContext} from the site's current brand profile and latest crawl. */
@Component
public class ContentContextLoader {

    static final int MAX_LINK_CANDIDATES = 40;
    static final int MAX_COMPARE_PAGES = 300;

    public record Loaded(ContentContext context, BrandProfile brandProfile) {
    }

    private final SiteRepository sites;
    private final BrandProfileService brandProfiles;
    private final CrawlJobRepository crawlJobs;
    private final PageRepository pages;

    public ContentContextLoader(SiteRepository sites, BrandProfileService brandProfiles,
                                CrawlJobRepository crawlJobs, PageRepository pages) {
        this.sites = sites;
        this.brandProfiles = brandProfiles;
        this.crawlJobs = crawlJobs;
        this.pages = pages;
    }

    @Transactional(readOnly = true)
    public Loaded load(ContentItem item) {
        Site site = sites.findByIdAndTenantId(item.getSiteId(), item.getTenantId()).orElseThrow();
        BrandProfile profile = brandProfiles.current(item.getTenantId(), site.getId());
        BrandProfileData brand = brandProfiles.parse(profile);
        CrawlJob crawl = crawlJobs.findFirstByTenantIdAndSiteIdAndStatusOrderByCreatedAtDesc(
                        item.getTenantId(), site.getId(), CrawlStatus.COMPLETED)
                .orElseThrow(() -> new ConflictException("Crawl the site first"));

        List<Page> live = pages.findAllByCrawlJobId(crawl.getId()).stream()
                .filter(p -> p.getStatusCode() != null && p.getStatusCode() == 200 && p.getContentText() != null)
                .sorted(Comparator.comparingInt(Page::getDepth).thenComparing(Page::getUrl))
                .toList();
        String targetKey = item.getTargetUrl() == null ? null : UrlUtils.comparisonKey(item.getTargetUrl());

        Set<String> known = live.stream().map(p -> UrlUtils.comparisonKey(p.getUrl())).collect(Collectors.toSet());
        List<ContentContext.LinkTarget> links = live.stream()
                .filter(p -> Boolean.TRUE.equals(p.getIndexable()))
                .filter(p -> !UrlUtils.comparisonKey(p.getUrl()).equals(targetKey))
                .limit(MAX_LINK_CANDIDATES)
                .map(p -> new ContentContext.LinkTarget(p.getUrl(), p.getTitle())).toList();
        List<SourcePage> others = live.stream()
                .filter(p -> !UrlUtils.comparisonKey(p.getUrl()).equals(targetKey))
                .limit(MAX_COMPARE_PAGES)
                .map(p -> new SourcePage(p.getUrl(), p.getTitle(), p.getContentText())).toList();
        SourcePage existing = targetKey == null ? null : live.stream()
                .filter(p -> UrlUtils.comparisonKey(p.getUrl()).equals(targetKey)).findFirst()
                .map(p -> new SourcePage(p.getUrl(), p.getTitle(), p.getContentText()))
                .orElseThrow(() -> new ConflictException("Target page was not found in the latest crawl"));

        ContentContext ctx = new ContentContext(item.getType(), item.getTargetKeyword(), item.getSecondaryKeywords(),
                item.getBrief(), site.getUrl(), brand, links, known, others, existing, item.getPendingFeedback());
        return new Loaded(ctx, profile);
    }
}
