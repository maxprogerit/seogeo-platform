package com.seogeo.content;

import com.seogeo.brand.BrandProfileData;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured data built in code from verified fields only (brand profile + approved draft),
 * never written by the model, so it cannot contain invented facts or invalid syntax.
 */
@Component
public class JsonLdBuilder {

    private final JsonMapper json;

    public JsonLdBuilder(JsonMapper json) {
        this.json = json;
    }

    public String build(ContentDraft d, BrandProfileData brand, String siteUrl, String pageUrl) {
        List<Map<String, Object>> graph = new ArrayList<>();
        String orgId = siteUrl + "#organization";

        Map<String, Object> org = new LinkedHashMap<>();
        org.put("@type", brand.serviceArea().isLocalBusiness() ? "LocalBusiness" : "Organization");
        org.put("@id", orgId);
        org.put("name", brand.businessName());
        org.put("url", siteUrl);
        if (brand.contact().phone() != null) {
            org.put("telephone", brand.contact().phone());
        }
        if (brand.contact().email() != null) {
            org.put("email", brand.contact().email());
        }
        if (brand.contact().address() != null) {
            org.put("address", brand.contact().address());
        }
        if (!brand.serviceArea().areas().isEmpty()) {
            org.put("areaServed", brand.serviceArea().areas());
        }
        graph.add(org);

        Map<String, Object> page = new LinkedHashMap<>();
        page.put("@type", "WebPage");
        page.put("@id", pageUrl + "#webpage");
        page.put("url", pageUrl);
        page.put("name", d.title());
        page.put("description", d.metaDescription());
        page.put("inLanguage", brand.language());
        page.put("publisher", Map.of("@id", orgId));
        graph.add(page);

        if (!d.faq().isEmpty()) {
            List<Map<String, Object>> questions = d.faq().stream().map(f -> Map.<String, Object>of(
                    "@type", "Question",
                    "name", f.question(),
                    "acceptedAnswer", Map.of("@type", "Answer", "text", f.answer()))).toList();
            graph.add(Map.of("@type", "FAQPage", "@id", pageUrl + "#faq", "mainEntity", questions));
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("@context", "https://schema.org");
        root.put("@graph", graph);
        return json.writeValueAsString(root);
    }
}
