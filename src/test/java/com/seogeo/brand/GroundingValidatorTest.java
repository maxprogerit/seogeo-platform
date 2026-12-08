package com.seogeo.brand;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroundingValidatorTest {

    private final GroundingValidator validator =
            new GroundingValidator(Validation.buildDefaultValidatorFactory().getValidator());

    private final List<SourcePage> pages = List.of(
            new SourcePage("https://www.loodgieter.nl/", "Home", "Bel ons: 020 - 123 45 67 of mail info@loodgieter.nl"),
            new SourcePage("https://www.loodgieter.nl/diensten", "Diensten", "Lekkage, cv-ketel onderhoud"));

    static BrandProfileData profile(String serviceUrl, String phone, String email) {
        return new BrandProfileData("Loodgieter BV", "Loodgieter in Amsterdam", "nl",
                new BrandProfileData.ToneOfVoice("Direct", "informal", "informal_you", List.of("direct")),
                List.of(new BrandProfileData.Service("Lekkage", "Lekkages verhelpen", serviceUrl)),
                List.of(), List.of(), new BrandProfileData.ServiceArea(true, "Amsterdam", List.of()),
                new BrandProfileData.Contact(phone, email, null), List.of(), List.of());
    }

    @Test
    void acceptsGroundedProfileWithUrlAndPhoneVariants() {
        // http vs https, no www, international phone format: all still match the source.
        var p = profile("http://loodgieter.nl/diensten", "+31 20 1234567", "INFO@loodgieter.nl");
        assertThat(validator.problems(p, pages)).isEmpty();
    }

    @Test
    void flagsInventedUrlPhoneAndEmail() {
        var p = profile("https://www.loodgieter.nl/prijzen", "020 999 8888", "sales@loodgieter.nl");
        assertThat(validator.problems(p, pages)).hasSize(3)
                .anyMatch(s -> s.contains("/prijzen"))
                .anyMatch(s -> s.contains("phone"))
                .anyMatch(s -> s.contains("email"));
    }

    @Test
    void stripRemovesOnlyUngroundedFacts() {
        var p = profile("https://www.loodgieter.nl/prijzen", "020 999 8888", "info@loodgieter.nl");
        var stripped = validator.stripUngrounded(p, pages);
        assertThat(stripped.services()).isEmpty();
        assertThat(stripped.contact().phone()).isNull();
        assertThat(stripped.contact().email()).isEqualTo("info@loodgieter.nl");
    }

    @Test
    void phoneDigitsDoNotMergeAcrossUnrelatedNumbers() {
        assertThat(GroundingValidator.phoneAppears("0201234567", "Since 2020 we have 1234567 customers"))
                .isFalse();
    }

    @Test
    void reportsSchemaViolationsFirst() {
        var bad = new BrandProfileData("", "x", "Dutch", null, List.of(), List.of(), List.of(),
                new BrandProfileData.ServiceArea(false, null, List.of()),
                new BrandProfileData.Contact(null, null, null), List.of(), List.of());
        assertThat(validator.problems(bad, pages)).anyMatch(s -> s.startsWith("language"))
                .anyMatch(s -> s.startsWith("businessName")).anyMatch(s -> s.startsWith("toneOfVoice"));
    }
}
