package com.seogeo.brand;

import com.seogeo.crawl.UrlUtils;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Guardrail against hallucination: every cited URL must be one of the pages the model was given,
 * and contact details must literally appear in the page text.
 */
@Component
public class GroundingValidator {

    private final Validator beanValidator;

    public GroundingValidator(Validator beanValidator) {
        this.beanValidator = beanValidator;
    }

    public List<String> problems(BrandProfileData d, List<SourcePage> pages) {
        List<String> problems = new ArrayList<>();
        for (ConstraintViolation<BrandProfileData> v : beanValidator.validate(d)) {
            problems.add(v.getPropertyPath() + ": " + v.getMessage());
        }
        if (!problems.isEmpty()) {
            return problems;
        }
        Set<String> known = knownUrls(pages);
        if (d.services().isEmpty()) {
            problems.add("services is empty; list at least the services described on the pages");
        }
        for (BrandProfileData.Service s : d.services()) {
            if (!known.contains(UrlUtils.comparisonKey(s.sourceUrl()))) {
                problems.add("service '" + s.name() + "' cites " + s.sourceUrl() + ", which is not one of the given pages");
            }
        }
        for (BrandProfileData.Usp u : d.usps()) {
            if (!known.contains(UrlUtils.comparisonKey(u.sourceUrl()))) {
                problems.add("USP '" + u.claim() + "' cites " + u.sourceUrl() + ", which is not one of the given pages");
            }
        }
        String allText = pages.stream().map(SourcePage::text).collect(Collectors.joining("\n"));
        if (d.contact().phone() != null && !phoneAppears(d.contact().phone(), allText)) {
            problems.add("phone " + d.contact().phone() + " does not appear on the pages");
        }
        if (d.contact().email() != null
                && !allText.toLowerCase(Locale.ROOT).contains(d.contact().email().toLowerCase(Locale.ROOT))) {
            problems.add("email " + d.contact().email() + " does not appear on the pages");
        }
        return problems;
    }

    /** Last resort after a failed repair: drop every unverifiable fact instead of storing it. */
    public BrandProfileData stripUngrounded(BrandProfileData d, List<SourcePage> pages) {
        Set<String> known = knownUrls(pages);
        String allText = pages.stream().map(SourcePage::text).collect(Collectors.joining("\n"));
        var services = d.services().stream()
                .filter(s -> known.contains(UrlUtils.comparisonKey(s.sourceUrl()))).toList();
        var usps = d.usps().stream().filter(u -> known.contains(UrlUtils.comparisonKey(u.sourceUrl()))).toList();
        String phone = d.contact().phone() != null && phoneAppears(d.contact().phone(), allText)
                ? d.contact().phone() : null;
        String email = d.contact().email() != null
                && allText.toLowerCase(Locale.ROOT).contains(d.contact().email().toLowerCase(Locale.ROOT))
                ? d.contact().email() : null;
        return new BrandProfileData(d.businessName(), d.summary(), d.language(), d.toneOfVoice(), services,
                d.targetAudiences(), usps, d.serviceArea(),
                new BrandProfileData.Contact(phone, email, d.contact().address()),
                d.competitorsMentioned(), d.missingInformation());
    }

    private static Set<String> knownUrls(List<SourcePage> pages) {
        return pages.stream().map(p -> UrlUtils.comparisonKey(p.url())).collect(Collectors.toSet());
    }

    /** Compares the last 9 digits, so "+31 20 123 4567" matches "020-1234567". */
    static boolean phoneAppears(String phone, String text) {
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 6) {
            return false;
        }
        String tail = digits.length() > 9 ? digits.substring(digits.length() - 9) : digits;
        // Collapse separators inside digit groups only, so unrelated numbers do not merge across words.
        String compact = text.replaceAll("(?<=\\d)[\\s.\\-()/]+(?=\\d)", "");
        return compact.contains(tail);
    }
}
