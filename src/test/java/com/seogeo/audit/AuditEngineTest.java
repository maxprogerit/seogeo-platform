package com.seogeo.audit;

import com.seogeo.audit.AuditInput.AuditPage;
import com.seogeo.audit.AuditInput.SiteResources;
import com.seogeo.audit.AuditOutcome.Finding;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class AuditEngineTest {

    private final AuditEngine engine = new AuditEngine();

    private static AuditPage good(String url, List<String> outlinks) {
        return new AuditPage(url, 1, 200, "text/html", 300,
                "A perfectly fine page title " + url.hashCode(),
                "A meta description that is long enough to pass the seventy character minimum check " + url.hashCode(),
                1, url, true, 600, List.of("Service"), "nl", true, 0, outlinks);
    }

    private static SiteResources healthyResources(Set<String> sitemap) {
        return new SiteResources("User-agent: *\nAllow: /\n", sitemap, true);
    }

    private static Map<IssueType, Finding> byType(AuditOutcome o) {
        return o.findings().stream().collect(Collectors.toMap(Finding::type, Function.identity()));
    }

    @Test
    void healthySiteScoresHighAndOnlyMissesOrgAndFaqSchema() {
        List<AuditPage> pages = List.of(
                good("https://example.nl/", List.of("https://example.nl/a")),
                good("https://example.nl/a", List.of("https://example.nl/")));
        AuditOutcome o = engine.run(new AuditInput("https://example.nl/", pages,
                healthyResources(Set.of("example.nl/", "example.nl/a")), false));

        assertThat(byType(o).keySet())
                .containsExactlyInAnyOrder(IssueType.NO_ORGANIZATION_SCHEMA, IssueType.NO_FAQ_SCHEMA);
        assertThat(o.technicalScore()).isEqualTo(100);
        assertThat(o.onPageScore()).isEqualTo(100);
        assertThat(o.aiScore()).isEqualTo(90);
    }

    @Test
    void detectsBrokenLinksDuplicatesAndOnPageProblems() {
        AuditPage home = new AuditPage("https://example.nl/", 0, 200, "text/html", 2500,
                "Same", null, 0, null, true, 50, List.of(), null, false, 3,
                List.of("https://example.nl/gone", "https://example.nl/old", "https://example.nl/b"));
        AuditPage b = new AuditPage("https://example.nl/b", 1, 200, "text/html", 200,
                "same", "short", 2, "https://example.nl/", true, 900, List.of(), "nl", true, 0, List.of());
        AuditPage gone = new AuditPage("https://example.nl/gone", 1, 404, "text/html", 50,
                null, null, null, null, false, null, List.of(), null, null, null, List.of());
        AuditPage old = new AuditPage("https://example.nl/old", 1, 301, null, 50,
                null, null, null, null, null, null, List.of(), null, null, null, List.of("https://example.nl/b"));

        AuditOutcome o = engine.run(new AuditInput("http://example.nl/", List.of(home, b, gone, old),
                new SiteResources(null, null, false), false));
        Map<IssueType, Finding> f = byType(o);

        assertThat(f).containsKeys(IssueType.NO_HTTPS, IssueType.ROBOTS_MISSING, IssueType.SITEMAP_MISSING,
                IssueType.LLMS_TXT_MISSING, IssueType.PAGE_ERROR_4XX, IssueType.BROKEN_INTERNAL_LINKS,
                IssueType.INTERNAL_LINKS_TO_REDIRECTS, IssueType.TITLE_DUPLICATE, IssueType.TITLE_TOO_SHORT,
                IssueType.META_DESCRIPTION_MISSING, IssueType.META_DESCRIPTION_LENGTH, IssueType.H1_MISSING,
                IssueType.H1_MULTIPLE, IssueType.THIN_CONTENT, IssueType.SLOW_RESPONSE,
                IssueType.IMAGES_MISSING_ALT, IssueType.HTML_LANG_MISSING, IssueType.MISSING_VIEWPORT,
                IssueType.CANONICAL_MISSING, IssueType.CANONICAL_POINTS_ELSEWHERE);
        assertThat(f.get(IssueType.BROKEN_INTERNAL_LINKS).samples())
                .containsExactly("https://example.nl/ -> https://example.nl/gone");
        assertThat(f.get(IssueType.TITLE_DUPLICATE).affected()).isEqualTo(2);
        // Critical issues come first.
        assertThat(o.findings().getFirst().type().severity).isEqualTo(Severity.CRITICAL);
        assertThat(o.technicalScore()).isLessThan(50);
    }

    @Test
    void flagsBlockedAiCrawlersAndSitemapGaps() {
        List<AuditPage> pages = List.of(
                good("https://www.example.nl/", List.of("https://www.example.nl/a")),
                good("https://www.example.nl/a", List.of()));
        String robots = "User-agent: *\nAllow: /\n\nUser-agent: GPTBot\nUser-agent: ClaudeBot\nDisallow: /\n";
        AuditOutcome o = engine.run(new AuditInput("https://www.example.nl/", pages,
                new SiteResources(robots, Set.of("example.nl/", "example.nl/unlinked"), true), false));
        Map<IssueType, Finding> f = byType(o);

        assertThat(f.get(IssueType.AI_CRAWLERS_BLOCKED).detail()).isEqualTo("Blocked: GPTBot, ClaudeBot");
        assertThat(f.get(IssueType.ORPHAN_SITEMAP_URLS).samples()).containsExactly("example.nl/unlinked");
        assertThat(f.get(IssueType.NOT_IN_SITEMAP).samples()).containsExactly("https://www.example.nl/a");
    }

    @Test
    void unreachableSiteScoresZero() {
        AuditPage failed = new AuditPage("https://example.nl/", 0, null, null, null, null, null, null, null,
                null, null, List.of(), null, null, null, List.of());
        AuditOutcome o = engine.run(new AuditInput("https://example.nl/", List.of(failed),
                new SiteResources(null, null, false), false));
        assertThat(o.score()).isZero();
        assertThat(o.findings()).extracting(Finding::type).containsExactly(IssueType.SITE_UNREACHABLE);
    }
}
