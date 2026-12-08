package com.seogeo.geo;

import com.seogeo.site.Site;
import com.seogeo.site.SiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;

/** Queues weekly tracking runs. Safe with several app instances: only the lock holder schedules. */
@Component
@ConditionalOnProperty(value = "app.jobs.enabled", havingValue = "true")
public class GeoScheduler {

    private static final Logger log = LoggerFactory.getLogger(GeoScheduler.class);
    private static final long LOCK_KEY = 0x6E0_5C4ED;

    private final SiteRepository sites;
    private final GeoRunRepository runs;
    private final GeoPromptRepository prompts;
    private final GeoService geo;
    private final GeoProperties props;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public GeoScheduler(SiteRepository sites, GeoRunRepository runs, GeoPromptRepository prompts, GeoService geo,
                        GeoProperties props, JdbcTemplate jdbc, TransactionTemplate tx) {
        this.sites = sites;
        this.runs = runs;
        this.prompts = prompts;
        this.geo = geo;
        this.props = props;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Scheduled(cron = "${app.geo.schedule-cron}", zone = "UTC")
    public void scheduleWeeklyRuns() {
        tx.executeWithoutResult(s -> {
            Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, LOCK_KEY);
            if (!Boolean.TRUE.equals(locked)) {
                return;
            }
            int queued = 0;
            for (Site site : sites.findAllByGeoEnabledTrue()) {
                if (dueForRun(site)) {
                    try {
                        geo.startRun(site.getTenantId(), site.getId(), GeoRun.Trigger.SCHEDULE);
                        queued++;
                    } catch (RuntimeException e) {
                        log.warn("Could not schedule GEO run for site {}: {}", site.getId(), e.getMessage());
                    }
                }
            }
            log.info("GEO scheduler queued {} runs", queued);
        });
    }

    boolean dueForRun(Site site) {
        Instant cutoff = Instant.now().minus(Duration.ofDays(props.minDaysBetweenRuns()));
        return prompts.countByTenantIdAndSiteIdAndActiveTrue(site.getTenantId(), site.getId()) > 0
                && !runs.existsBySiteIdAndCreatedAtAfter(site.getId(), cutoff)
                && !runs.existsBySiteIdAndStatusIn(site.getId(), EnumSet.of(GeoRun.Status.QUEUED, GeoRun.Status.RUNNING));
    }
}
