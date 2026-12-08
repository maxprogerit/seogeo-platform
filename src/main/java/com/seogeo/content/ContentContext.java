package com.seogeo.content;

import com.seogeo.brand.BrandProfileData;
import com.seogeo.brand.SourcePage;

import java.util.List;
import java.util.Set;

/**
 * Everything the pipeline needs for one page, loaded up front so the pipeline itself
 * touches neither the database nor the network (except the LLM).
 *
 * @param linkCandidates pages the writer may link to
 * @param knownUrlKeys   comparison keys of every live page of the site, for link validation
 * @param otherPages     existing pages to check for duplicate content (target page excluded)
 * @param existingPage   the page being optimized, or null for a new page
 * @param feedback       instructions from a human reviewer for this version, or null
 */
public record ContentContext(
        ContentType type, String targetKeyword, List<String> secondaryKeywords, String brief,
        String siteUrl, BrandProfileData brand, List<LinkTarget> linkCandidates, Set<String> knownUrlKeys,
        List<SourcePage> otherPages, SourcePage existingPage, String feedback) {

    public record LinkTarget(String url, String title) {
    }

    int minWords() {
        return type == ContentType.NEW_PAGE ? 500 : 300;
    }
}
