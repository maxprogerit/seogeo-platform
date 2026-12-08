package com.seogeo.audit;

import com.seogeo.audit.AuditInput.AuditPage;
import com.seogeo.audit.AuditOutcome.Finding;
import com.seogeo.crawl.RobotsRules;
import com.seogeo.crawl.UrlUtils;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Pure rules engine: crawl facts in, prioritized findings and scores out. */
@Component
public class AuditEngine {

    static final int MAX_SAMPLES = 20;
    static final int SLOW_MS = 1500;
    static final int THIN_WORDS = 200;
    static final List<String> AI_BOTS = List.of(
            "GPTBot", "OAI-SearchBot", "ChatGPT-User", "ClaudeBot", "Claude-SearchBot",
            "PerplexityBot", "Google-Extended");

    public AuditOutcome run(AuditInput in) {
        List<Finding> findings = new ArrayList<>();
        List<AuditPage> content = in.pages().stream().filter(AuditPage::isOkHtml).toList();

        if (content.isEmpty()) {
            findings.add(new Finding(IssueType.SITE_UNREACHABLE, 1, List.of(in.siteUrl()), null));
            return new AuditOutcome(0, 0, 0, 0, findings);
        }

        siteLevel(in, content, findings);
        statusAndLinks(in, findings);
        onPage(content, findings);

        List<AuditPage> indexable = content.stream().filter(p -> Boolean.TRUE.equals(p.indexable())).toList();
        pageRule(findings, IssueType.NOINDEX_PAGES, content, p -> !Boolean.TRUE.equals(p.indexable()));
        pageRule(findings, IssueType.CANONICAL_MISSING, indexable, p -> p.canonical() == null);
        pageRule(findings, IssueType.CANONICAL_POINTS_ELSEWHERE, indexable,
                p -> p.canonical() != null && !sameUrl(p.canonical(), p.url()));
        pageRule(findings, IssueType.SLOW_RESPONSE, content,
                p -> p.responseMs() != null && p.responseMs() > SLOW_MS);
        pageRule(findings, IssueType.DEEP_PAGES, indexable, p -> p.depth() > 3);
        pageRule(findings, IssueType.MISSING_VIEWPORT, content, p -> !Boolean.TRUE.equals(p.hasViewport()));
        pageRule(findings, IssueType.PAGES_WITHOUT_SCHEMA, indexable, p -> p.schemaTypes().isEmpty());

        if (in.resources().sitemapUrls() != null) {
            Set<String> sitemap = in.resources().sitemapUrls();
            pageRule(findings, IssueType.NOT_IN_SITEMAP, indexable, p -> !sitemap.contains(norm(p.url())));
            if (!in.crawlCapped()) {
                Set<String> crawled = in.pages().stream().map(p -> norm(p.url())).collect(Collectors.toSet());
                List<String> orphans = sitemap.stream().filter(u -> !crawled.contains(u)).sorted().toList();
                add(findings, IssueType.ORPHAN_SITEMAP_URLS, orphans.size(), orphans, null);
            }
        }

        findings.sort(Comparator.comparing((Finding f) -> f.type().severity)
                .thenComparing(Comparator.comparingInt(Finding::affected).reversed()));
        return score(findings, content.size());
    }

    private void siteLevel(AuditInput in, List<AuditPage> content, List<Finding> findings) {
        if (in.siteUrl().startsWith("http://")) {
            site(findings, IssueType.NO_HTTPS, null);
        }
        String robotsTxt = in.resources().robotsTxt();
        if (robotsTxt == null) {
            site(findings, IssueType.ROBOTS_MISSING, null);
        } else {
            RobotsRules robots = RobotsRules.parse(robotsTxt);
            if (!robots.isAllowed("/")) {
                site(findings, IssueType.ROBOTS_BLOCKS_ALL, null);
            }
            List<String> blocked = AI_BOTS.stream().filter(bot -> !robots.isAllowed(bot, "/")).toList();
            if (!blocked.isEmpty()) {
                findings.add(new Finding(IssueType.AI_CRAWLERS_BLOCKED, blocked.size(), List.of(),
                        "Blocked: " + String.join(", ", blocked)));
            }
        }
        if (in.resources().sitemapUrls() == null) {
            site(findings, IssueType.SITEMAP_MISSING, null);
        }
        if (!in.resources().hasLlmsTxt()) {
            site(findings, IssueType.LLMS_TXT_MISSING, null);
        }
        Set<String> types = content.stream().flatMap(p -> p.schemaTypes().stream())
                .collect(Collectors.toSet());
        boolean hasOrg = types.stream().anyMatch(t -> t.equals("Organization") || t.equals("LocalBusiness")
                || t.endsWith("Business") || t.equals("Corporation") || t.equals("ProfessionalService"));
        if (!hasOrg) {
            site(findings, IssueType.NO_ORGANIZATION_SCHEMA, null);
        }
        if (!types.contains("FAQPage")) {
            site(findings, IssueType.NO_FAQ_SCHEMA, null);
        }
    }

    private void statusAndLinks(AuditInput in, List<Finding> findings) {
        pageRule(findings, IssueType.PAGE_ERROR_4XX, in.pages(),
                p -> p.statusCode() != null && p.statusCode() >= 400 && p.statusCode() < 500);
        pageRule(findings, IssueType.PAGE_ERROR_5XX, in.pages(), p -> p.statusCode() != null && p.statusCode() >= 500);
        pageRule(findings, IssueType.FETCH_FAILED, in.pages(), p -> p.statusCode() == null);

        Set<String> broken = new HashSet<>();
        Set<String> redirects = new HashSet<>();
        for (AuditPage p : in.pages()) {
            if (p.statusCode() == null || p.statusCode() >= 400) {
                broken.add(norm(p.url()));
            } else if (p.statusCode() >= 300) {
                redirects.add(norm(p.url()));
            }
        }
        linkRule(findings, IssueType.BROKEN_INTERNAL_LINKS, in.pages(), broken);
        linkRule(findings, IssueType.INTERNAL_LINKS_TO_REDIRECTS, in.pages(), redirects);
    }

    private void onPage(List<AuditPage> content, List<Finding> findings) {
        pageRule(findings, IssueType.TITLE_MISSING, content, p -> p.title() == null);
        pageRule(findings, IssueType.TITLE_TOO_LONG, content, p -> p.title() != null && p.title().length() > 60);
        pageRule(findings, IssueType.TITLE_TOO_SHORT, content, p -> p.title() != null && p.title().length() < 20);
        duplicates(findings, IssueType.TITLE_DUPLICATE, content, AuditPage::title);
        pageRule(findings, IssueType.META_DESCRIPTION_MISSING, content, p -> p.metaDescription() == null);
        pageRule(findings, IssueType.META_DESCRIPTION_LENGTH, content, p -> p.metaDescription() != null
                && (p.metaDescription().length() < 70 || p.metaDescription().length() > 160));
        duplicates(findings, IssueType.META_DESCRIPTION_DUPLICATE, content, AuditPage::metaDescription);
        pageRule(findings, IssueType.H1_MISSING, content, p -> p.h1Count() != null && p.h1Count() == 0);
        pageRule(findings, IssueType.H1_MULTIPLE, content, p -> p.h1Count() != null && p.h1Count() > 1);
        pageRule(findings, IssueType.THIN_CONTENT, content.stream()
                .filter(p -> Boolean.TRUE.equals(p.indexable())).toList(),
                p -> p.wordCount() != null && p.wordCount() < THIN_WORDS);
        pageRule(findings, IssueType.IMAGES_MISSING_ALT, content,
                p -> p.imagesMissingAlt() != null && p.imagesMissingAlt() > 0);
        pageRule(findings, IssueType.HTML_LANG_MISSING, content, p -> p.htmlLang() == null);
    }

    /** Score per category: 100 minus weighted penalties; page-level penalties scale with the affected share. */
    private AuditOutcome score(List<Finding> findings, int contentPages) {
        Map<IssueCategory, Double> penalty = new EnumMap<>(IssueCategory.class);
        for (Finding f : findings) {
            IssueType t = f.type();
            double factor = t.siteLevel ? 1.0 : 0.3 + 0.7 * Math.min(1.0, (double) f.affected() / contentPages);
            penalty.merge(t.category, t.severity.weight * factor, Double::sum);
        }
        int technical = clampScore(penalty.getOrDefault(IssueCategory.TECHNICAL, 0.0));
        int onPage = clampScore(penalty.getOrDefault(IssueCategory.ON_PAGE, 0.0));
        int ai = clampScore(penalty.getOrDefault(IssueCategory.AI_READINESS, 0.0));
        int overall = (int) Math.round(0.4 * technical + 0.35 * onPage + 0.25 * ai);
        return new AuditOutcome(overall, technical, onPage, ai, List.copyOf(findings));
    }

    private static int clampScore(double penalty) {
        return (int) Math.max(0, Math.round(100 - penalty));
    }

    private static void pageRule(List<Finding> out, IssueType type, List<AuditPage> pages, Predicate<AuditPage> bad) {
        List<String> urls = pages.stream().filter(bad).map(AuditPage::url).toList();
        add(out, type, urls.size(), urls, null);
    }

    private static void linkRule(List<Finding> out, IssueType type, List<AuditPage> pages, Set<String> targets) {
        if (targets.isEmpty()) {
            return;
        }
        List<String> samples = new ArrayList<>();
        int sourcePages = 0;
        for (AuditPage p : pages) {
            List<String> hits = p.outlinks().stream().filter(l -> targets.contains(norm(l))).toList();
            if (!hits.isEmpty()) {
                sourcePages++;
                for (String h : hits) {
                    if (samples.size() < MAX_SAMPLES) {
                        samples.add(p.url() + " -> " + h);
                    }
                }
            }
        }
        add(out, type, sourcePages, samples, null);
    }

    private static void duplicates(List<Finding> out, IssueType type, List<AuditPage> pages,
                                   java.util.function.Function<AuditPage, String> field) {
        Map<String, List<String>> groups = new HashMap<>();
        for (AuditPage p : pages) {
            String v = field.apply(p);
            if (v != null) {
                groups.computeIfAbsent(v.trim().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(p.url());
            }
        }
        List<String> dupUrls = groups.values().stream().filter(g -> g.size() > 1)
                .flatMap(List::stream).sorted().toList();
        long groupCount = groups.values().stream().filter(g -> g.size() > 1).count();
        add(out, type, dupUrls.size(), dupUrls, groupCount > 0 ? groupCount + " groups of duplicates" : null);
    }

    private static void add(List<Finding> out, IssueType type, int affected, List<String> urls, String detail) {
        if (affected > 0) {
            out.add(new Finding(type, affected, urls.stream().limit(MAX_SAMPLES).toList(), detail));
        }
    }

    private static void site(List<Finding> out, IssueType type, String detail) {
        out.add(new Finding(type, 1, List.of(), detail));
    }

    /** Comparison key: ignores scheme and "www.", so http/https and www/non-www variants match. */
    static String norm(String url) {
        URI u = UrlUtils.parseHttp(url);
        if (u == null) {
            return url;
        }
        String n = UrlUtils.normalize(u);
        String rest = n.substring(n.indexOf("://") + 3);
        return rest.regionMatches(true, 0, "www.", 0, 4) ? rest.substring(4) : rest;
    }

    private static boolean sameUrl(String a, String b) {
        return norm(a).equals(norm(b));
    }
}
