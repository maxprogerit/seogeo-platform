package com.seogeo.brand;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Java mirror of schemas/brand-profile.json. Bean Validation applies to user edits too. */
public record BrandProfileData(
        @NotBlank @Size(max = 200) String businessName,
        @NotBlank @Size(max = 1000) String summary,
        @NotBlank @Pattern(regexp = "[a-z]{2}") String language,
        @NotNull @Valid ToneOfVoice toneOfVoice,
        @NotNull @Size(max = 50) List<@Valid Service> services,
        @NotNull @Size(max = 20) List<@Valid Audience> targetAudiences,
        @NotNull @Size(max = 30) List<@Valid Usp> usps,
        @NotNull @Valid ServiceArea serviceArea,
        @NotNull @Valid Contact contact,
        @NotNull List<String> competitorsMentioned,
        @NotNull List<String> missingInformation) {

    public record ToneOfVoice(@NotBlank String description,
                              @NotBlank @Pattern(regexp = "formal|neutral|informal") String formality,
                              @NotBlank @Pattern(regexp = "formal_you|informal_you|none") String addressesReaderAs,
                              @NotNull List<String> traits) {
    }

    public record Service(@NotBlank String name, @NotBlank String description, @NotBlank String sourceUrl) {
    }

    public record Audience(@NotBlank String name, @NotNull List<String> needs) {
    }

    public record Usp(@NotBlank String claim, @NotBlank String sourceUrl) {
    }

    public record ServiceArea(boolean isLocalBusiness, String primaryLocation, @NotNull List<String> areas) {
    }

    public record Contact(String phone, String email, String address) {
    }
}
