package com.seogeo.dashboard;

import com.seogeo.auth.AppUserRepository;
import com.seogeo.auth.AuthDtos;
import com.seogeo.auth.AuthService;
import com.seogeo.brand.BrandProfile;
import com.seogeo.brand.BrandProfileService;
import com.seogeo.content.ContentDtos;
import com.seogeo.content.ContentService;
import com.seogeo.content.ContentType;
import com.seogeo.crawl.CrawlJob;
import com.seogeo.crawl.CrawlService;
import com.seogeo.crawl.CrawlStatus;
import com.seogeo.geo.GeoRun;
import com.seogeo.geo.GeoService;
import com.seogeo.site.Site;
import com.seogeo.site.SiteDtos;
import com.seogeo.site.SiteService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Demo mode only: creates a ready-to-explore workspace (demo@seogeo.dev / demo-password) by running the real
 * flow against the bundled demo site: crawl, audit, brand profile, GEO prompts, eight weekly tracking runs
 * (backdated so the trend chart has history) and three pages waiting for review.
 */
@Component
@ConditionalOnProperty(value = "app.demo.enabled", havingValue = "true")
public class DemoSeeder {

    public static final String EMAIL = "demo@seogeo.dev";
    public static final String PASSWORD = "demo-password";
    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

    private final AppUserRepository users;
    private final AuthService auth;
    private final SiteService sites;
    private final CrawlService crawls;
    private final BrandProfileService brand;
    private final GeoService geo;
    private final ContentService content;
    private final JdbcTemplate jdbc;
    private final String siteUrl;

    public DemoSeeder(AppUserRepository users, AuthService auth, SiteService sites, CrawlService crawls,
                      BrandProfileService brand, GeoService geo, ContentService content, JdbcTemplate jdbc,
                      @Value("${app.demo.site-url}") String siteUrl) {
        this.users = users;
        this.auth = auth;
        this.sites = sites;
        this.crawls = crawls;
        this.brand = brand;
        this.geo = geo;
        this.content = content;
        this.jdbc = jdbc;
        this.siteUrl = siteUrl;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seedInBackground() {
        if (users.existsByEmailIgnoreCase(EMAIL)) {
            return;
        }
        Thread.ofVirtual().name("demo-seeder").start(() -> {
            try {
                seed();
            } catch (Exception e) {
                log.error("Demo seeding failed; log in and run the steps by hand", e);
            }
        });
    }

    void seed() throws InterruptedException {
        log.info("Seeding demo workspace {} for {}", EMAIL, siteUrl);
        auth.register(new AuthDtos.RegisterRequest("Northside Plumbing (demo)", EMAIL, PASSWORD));
        UUID tenant = users.findByEmailIgnoreCase(EMAIL).orElseThrow().getTenantId();
        Site site = sites.create(tenant, new SiteDtos.CreateSiteRequest(siteUrl, "Northside Plumbing"));

        CrawlJob crawl = crawls.start(tenant, site.getId(), 50);
        CrawlStatus crawlStatus = await(() -> crawls.get(tenant, crawl.getId()).getStatus(),
                s -> s == CrawlStatus.COMPLETED || s == CrawlStatus.FAILED);
        if (crawlStatus != CrawlStatus.COMPLETED) {
            throw new IllegalStateException("Demo crawl failed: " + crawls.get(tenant, crawl.getId()).getError());
        }
        BrandProfile p = brand.generate(tenant, site.getId());
        await(() -> brand.get(tenant, p.getId()).getStatus(), s -> s == BrandProfile.Status.READY
                || s == BrandProfile.Status.FAILED);

        geo.suggestPrompts(tenant, site.getId());
        geo.addCompetitor(tenant, site.getId(), "AquaPro Amsterdam", List.of("AquaPro"), "aquapro.example");
        geo.addCompetitor(tenant, site.getId(), "CityFix Services", List.of("CityFix"), null);
        geo.updateSettings(tenant, site.getId(), true, 3);
        for (int weeksAgo = 7; weeksAgo >= 0; weeksAgo--) {
            GeoRun run = geo.startRun(tenant, site.getId(), weeksAgo == 0 ? GeoRun.Trigger.MANUAL : GeoRun.Trigger.SCHEDULE);
            await(() -> geo.getRun(tenant, run.getId()).getStatus(),
                    s -> s != GeoRun.Status.QUEUED && s != GeoRun.Status.RUNNING);
            if (weeksAgo > 0) {
                Duration back = Duration.ofDays(7L * weeksAgo);
                jdbc.update("UPDATE geo_runs SET created_at = created_at - ?::interval, finished_at = finished_at - ?::interval "
                        + "WHERE id = ?", back.toDays() + " days", back.toDays() + " days", run.getId());
            }
        }

        content.create(tenant, site.getId(), new ContentDtos.CreateRequest(ContentType.NEW_PAGE,
                "emergency plumber amsterdam", List.of("24/7 plumber"), null, "Stress that we pick up at night too."));
        content.create(tenant, site.getId(), new ContentDtos.CreateRequest(ContentType.NEW_PAGE,
                "boiler repair amsterdam", List.of(), null, null));
        content.create(tenant, site.getId(), new ContentDtos.CreateRequest(ContentType.OPTIMIZE_PAGE,
                "leak repair amsterdam", List.of(), siteUrl.replaceAll("/$", "") + "/services/leak-repair", null));
        log.info("Demo workspace ready: log in as {} / {}", EMAIL, PASSWORD);
    }

    private static <T> T await(Supplier<T> state, java.util.function.Predicate<T> done) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofMinutes(3));
        T last = state.get();
        while (!done.test(last) && Instant.now().isBefore(deadline)) {
            Thread.sleep(500);
            last = state.get();
        }
        return last;
    }
}
