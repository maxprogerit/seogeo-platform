package com.seogeo.audit;

import static com.seogeo.audit.IssueCategory.AI_READINESS;
import static com.seogeo.audit.IssueCategory.ON_PAGE;
import static com.seogeo.audit.IssueCategory.TECHNICAL;
import static com.seogeo.audit.Severity.CRITICAL;
import static com.seogeo.audit.Severity.HIGH;
import static com.seogeo.audit.Severity.INFO;
import static com.seogeo.audit.Severity.LOW;
import static com.seogeo.audit.Severity.MEDIUM;

/**
 * Catalog of everything the audit can report. Texts live in code (versioned with the rules),
 * the database stores only the code and the measured facts.
 */
public enum IssueType {

    // --- technical, site level
    SITE_UNREACHABLE(TECHNICAL, CRITICAL, true, "Homepage could not be fetched",
            "Check that the domain resolves, the server is up and does not block our crawler."),
    NO_HTTPS(TECHNICAL, CRITICAL, true, "Site is not served over HTTPS",
            "Install a TLS certificate and redirect all http:// URLs to https:// with 301 redirects."),
    ROBOTS_BLOCKS_ALL(TECHNICAL, CRITICAL, true, "robots.txt blocks the whole site",
            "Remove 'Disallow: /' for User-agent: * unless the site must stay out of search."),
    ROBOTS_MISSING(TECHNICAL, LOW, true, "No robots.txt",
            "Add /robots.txt that allows crawling and points to the sitemap with a 'Sitemap:' line."),
    SITEMAP_MISSING(TECHNICAL, MEDIUM, true, "No XML sitemap found",
            "Publish /sitemap.xml listing every indexable page and reference it in robots.txt."),

    // --- technical, page level
    PAGE_ERROR_4XX(TECHNICAL, HIGH, false, "Pages return 4xx errors",
            "Restore the pages, or 301-redirect them to the closest relevant page and fix links pointing to them."),
    PAGE_ERROR_5XX(TECHNICAL, CRITICAL, false, "Pages return 5xx server errors",
            "Check server logs; 5xx responses make Google slow down crawling and drop pages."),
    FETCH_FAILED(TECHNICAL, HIGH, false, "Pages could not be fetched",
            "The request timed out or the connection failed. Check hosting performance and firewall rules."),
    BROKEN_INTERNAL_LINKS(TECHNICAL, HIGH, false, "Internal links point to broken pages",
            "Update or remove links to URLs that return errors."),
    INTERNAL_LINKS_TO_REDIRECTS(TECHNICAL, LOW, false, "Internal links point to redirects",
            "Link directly to the final URL to save crawl budget and pass full link value."),
    NOINDEX_PAGES(TECHNICAL, INFO, false, "Pages are excluded with noindex",
            "Confirm these pages should stay out of search results."),
    CANONICAL_MISSING(TECHNICAL, LOW, false, "Pages have no canonical tag",
            "Add <link rel=\"canonical\"> with the preferred URL to every indexable page."),
    CANONICAL_POINTS_ELSEWHERE(TECHNICAL, INFO, false, "Canonical points to a different URL",
            "Check that these pages are intended duplicates; otherwise make the canonical self-referencing."),
    SLOW_RESPONSE(TECHNICAL, MEDIUM, false, "Slow server response (> 1.5 s)",
            "Enable caching, a CDN or better hosting; slow responses hurt rankings and conversions."),
    DEEP_PAGES(TECHNICAL, LOW, false, "Pages more than 3 clicks from the homepage",
            "Link important pages from the homepage, menus or hub pages."),
    NOT_IN_SITEMAP(TECHNICAL, LOW, false, "Indexable pages missing from the sitemap",
            "Add these pages to the XML sitemap."),
    ORPHAN_SITEMAP_URLS(TECHNICAL, LOW, false, "Sitemap URLs not linked from the site",
            "Link these pages internally, or remove them from the sitemap if they are obsolete."),
    MISSING_VIEWPORT(TECHNICAL, MEDIUM, false, "No mobile viewport meta tag",
            "Add <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">."),

    // --- on-page
    TITLE_MISSING(ON_PAGE, HIGH, false, "Missing title tag",
            "Write a unique title of 30-60 characters with the main keyword and the brand."),
    TITLE_TOO_LONG(ON_PAGE, LOW, false, "Title longer than 60 characters",
            "Shorten the title so it is not truncated in search results."),
    TITLE_TOO_SHORT(ON_PAGE, LOW, false, "Title shorter than 20 characters",
            "Make the title more descriptive: service, location, brand."),
    TITLE_DUPLICATE(ON_PAGE, MEDIUM, false, "Duplicate titles",
            "Give every page a unique title that describes its specific content."),
    META_DESCRIPTION_MISSING(ON_PAGE, MEDIUM, false, "Missing meta description",
            "Write a 120-160 character description with a clear benefit and call to action."),
    META_DESCRIPTION_LENGTH(ON_PAGE, LOW, false, "Meta description too short or too long",
            "Keep meta descriptions between 70 and 160 characters."),
    META_DESCRIPTION_DUPLICATE(ON_PAGE, LOW, false, "Duplicate meta descriptions",
            "Write a unique description per page."),
    H1_MISSING(ON_PAGE, MEDIUM, false, "Missing H1 heading",
            "Add one H1 that states what the page is about."),
    H1_MULTIPLE(ON_PAGE, LOW, false, "Multiple H1 headings",
            "Keep one H1 per page and use H2/H3 for sections."),
    THIN_CONTENT(ON_PAGE, MEDIUM, false, "Thin content (< 200 words)",
            "Expand the page with useful detail: services, process, prices, FAQs, local information."),
    IMAGES_MISSING_ALT(ON_PAGE, LOW, false, "Images without alt text",
            "Describe each meaningful image in its alt attribute."),
    HTML_LANG_MISSING(ON_PAGE, LOW, false, "No lang attribute on <html>",
            "Set <html lang=\"nl\"> (or the page language) to help search engines and screen readers."),

    // --- AI readiness (GEO)
    AI_CRAWLERS_BLOCKED(AI_READINESS, HIGH, true, "AI assistants' crawlers are blocked in robots.txt",
            "Allow GPTBot, OAI-SearchBot, ClaudeBot, PerplexityBot and Google-Extended unless blocking is intended; "
                    + "blocked sites cannot be cited by AI assistants."),
    LLMS_TXT_MISSING(AI_READINESS, LOW, true, "No llms.txt",
            "Publish /llms.txt with a short description of the business and links to the key pages."),
    NO_ORGANIZATION_SCHEMA(AI_READINESS, MEDIUM, true, "No Organization or LocalBusiness structured data",
            "Add JSON-LD with name, address, phone, opening hours, service area and sameAs links on the homepage."),
    NO_FAQ_SCHEMA(AI_READINESS, LOW, true, "No FAQ content marked up",
            "Add FAQ sections answering real customer questions and mark them up with FAQPage schema."),
    PAGES_WITHOUT_SCHEMA(AI_READINESS, LOW, false, "Pages without any structured data",
            "Add relevant JSON-LD (Service, Product, Article, BreadcrumbList) so machines understand each page.");

    public final IssueCategory category;
    public final Severity severity;
    /** Site-level issues apply once; page-level issues are weighted by the share of affected pages. */
    public final boolean siteLevel;
    public final String title;
    public final String recommendation;

    IssueType(IssueCategory category, Severity severity, boolean siteLevel, String title, String recommendation) {
        this.category = category;
        this.severity = severity;
        this.siteLevel = siteLevel;
        this.title = title;
        this.recommendation = recommendation;
    }
}
