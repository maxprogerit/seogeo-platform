package com.seogeo.crawl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RobotsRulesTest {

    @Test
    void appliesStarGroupWithLongestMatch() {
        RobotsRules rules = RobotsRules.parse("""
                User-agent: Googlebot
                Disallow: /only-google

                User-agent: *
                Disallow: /admin
                Allow: /admin/public
                """);

        assertThat(rules.isAllowed("/")).isTrue();
        assertThat(rules.isAllowed("/only-google")).isTrue();
        assertThat(rules.isAllowed("/admin/settings")).isFalse();
        assertThat(rules.isAllowed("/admin/public/page")).isTrue();
    }

    @Test
    void emptyDisallowAllowsEverything() {
        assertThat(RobotsRules.parse("User-agent: *\nDisallow:").isAllowed("/anything")).isTrue();
    }
}
