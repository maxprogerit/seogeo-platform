package com.seogeo.geo;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CompetitorCandidatesTest {

    private static final String A1 = """
            A few good options in Amsterdam:

            - **De Loodgieter Amsterdam** — often used for urgent jobs
            - **Feenstra** — large installer, boilers and plumbing
            - **RRS (Riool Reinigings Service)** — drains

            Look for:
            - **24/7 emergency service**
            - **Clear call-out fee upfront**
            - **Hourly rate**: €60-90
            - **VAT**: usually included
            """;
    private static final String A2 = """
            - **Plumbers**: compare quotes
            1. **Feenstra**: national chain
            2. **De Loodgieter Amsterdam** - fast response
            3. **Northside Plumbing** — local
            **Important**: shut off the main valve.
            - **Typical price range in Amsterdam**
            """;
    private static final String A3 = "- **RRS** — drains only\n- **Hourly rate**: €70";

    @Test
    void keepsTitleCaseNamesSeenInTwoAnswersAndSkipsAdviceAndTrackedBrands() {
        GeoBrand own = new GeoBrand(null, null, "Northside Plumbing", List.of(), "northside-plumbing.example", true);
        List<CompetitorCandidates.Candidate> out = CompetitorCandidates.extract(List.of(A1, A2, A3 + "\n- **Plumbers** — ask around\n- **Severity**: minor\n- **Severity**: major, the severity decides the price"), List.of(own),
                List.of("best plumber in Amsterdam", "who fixes leaks?"), 10);

        assertThat(out).extracting(CompetitorCandidates.Candidate::name)
                .containsExactly("De Loodgieter Amsterdam", "Feenstra", "RRS");
        assertThat(out.getFirst().answers()).isEqualTo(2);
    }

    @Test
    void sentenceCaseAndAcronymsAreNotNames() {
        assertThat(CompetitorCandidates.looksLikeName("Hourly rate")).isFalse();
        assertThat(CompetitorCandidates.looksLikeName("CO-certificering")).isFalse();
        assertThat(CompetitorCandidates.looksLikeName("VAT")).isFalse();
        assertThat(CompetitorCandidates.looksLikeName("Loodgieter Van Den Berg")).isTrue();
        assertThat(CompetitorCandidates.looksLikeName("Werkspot.nl")).isTrue();
        assertThat(CompetitorCandidates.looksLikeName("Licensed/insured")).isFalse();
        assertThat(CompetitorCandidates.writtenInLowercase("Severity", "**Severity**: high. Severity matters")).isFalse();
        assertThat(CompetitorCandidates.writtenInLowercase("Severity", "**Severity**: the severity decides")).isTrue();
        assertThat(CompetitorCandidates.writtenInLowercase("Feenstra", "**Feenstra**, see feenstra.nl or https://www.feenstra.nl")).isFalse();
    }
}
