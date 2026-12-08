package com.seogeo.geo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MentionDetectorTest {

    static final UUID T = UUID.randomUUID(), S = UUID.randomUUID();
    final GeoBrand own = new GeoBrand(T, S, "Loodgieter Snel BV", List.of("Snel Loodgieters"), "loodgietersnel.nl", true);
    final GeoBrand rival = new GeoBrand(T, S, "Rapid Riool B.V.", List.of(), "rapidriool.nl", false);
    final GeoBrand café = new GeoBrand(T, S, "Café Noord", List.of(), null, false);

    @Test
    void findsNameWithoutLegalSuffixAndOrdersByFirstAppearance() {
        var a = MentionDetector.analyze("""
                1. **Rapid Riool** – snel ter plaatse.
                2. Loodgieter Snel – 24/7 bereikbaar, ook Loodgieter Snel BV genoemd.""", List.of(own, rival), "x.nl");
        assertThat(a.mentions()).extracting(MentionDetector.Mention::name)
                .containsExactly("Rapid Riool B.V.", "Loodgieter Snel BV");
        assertThat(a.ownPosition()).isEqualTo(2);
    }

    @Test
    void matchesAliasesDomainsAndIgnoresAccentsAndCase() {
        assertThat(MentionDetector.analyze("Probeer SNEL LOODGIETERS.", List.of(own), "x.nl").ownPosition()).isEqualTo(1);
        assertThat(MentionDetector.analyze("Kijk op loodgietersnel.nl voor prijzen", List.of(own), "x.nl")
                .ownPosition()).isEqualTo(1);
        assertThat(MentionDetector.analyze("Ga naar cafe noord!", List.of(café), "x.nl").mentions()).hasSize(1);
    }

    @Test
    void respectsWordBoundaries() {
        GeoBrand short_ = new GeoBrand(T, S, "Snel", List.of(), null, true);
        assertThat(MentionDetector.analyze("Een snelle loodgieter vinden", List.of(short_), "x.nl").mentions()).isEmpty();
        assertThat(MentionDetector.analyze("Niemand noemt ons", List.of(own, rival), "x.nl").ownPosition()).isNull();
    }

    @Test
    void extractsCitationsAndDetectsOwnSite() {
        var a = MentionDetector.analyze("Bronnen: https://www.loodgietersnel.nl/prijzen. en (https://rapidriool.nl/)",
                List.of(own, rival), "loodgietersnel.nl");
        assertThat(a.citedUrls()).containsExactly("https://www.loodgietersnel.nl/prijzen", "https://rapidriool.nl/");
        assertThat(a.ownCited()).isTrue();
        assertThat(MentionDetector.analyze("zie https://rapidriool.nl", List.of(own, rival), "loodgietersnel.nl")
                .ownCited()).isFalse();
    }

    @Test
    void stripsLegalSuffixes() {
        assertThat(MentionDetector.stripLegalSuffix("Acme B.V.")).isEqualTo("Acme");
        assertThat(MentionDetector.stripLegalSuffix("Acme GmbH")).isEqualTo("Acme");
        assertThat(MentionDetector.stripLegalSuffix("Acme")).isEqualTo("Acme");
    }
}
