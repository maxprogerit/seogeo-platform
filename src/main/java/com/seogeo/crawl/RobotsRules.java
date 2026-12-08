package com.seogeo.crawl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Minimal robots.txt support: Allow/Disallow prefixes from the "User-agent: *" group,
 * longest match wins. Wildcards and per-bot groups are a later improvement.
 */
final class RobotsRules {

    private record Rule(String prefix, boolean allow) {
    }

    private final List<Rule> rules;

    private RobotsRules(List<Rule> rules) {
        this.rules = rules;
    }

    static RobotsRules allowAll() {
        return new RobotsRules(List.of());
    }

    static RobotsRules parse(String robotsTxt) {
        List<Rule> rules = new ArrayList<>();
        boolean inStarGroup = false;
        boolean lastWasAgent = false;
        for (String raw : robotsTxt.split("\\R")) {
            String line = raw.contains("#") ? raw.substring(0, raw.indexOf('#')) : raw;
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if (key.equals("user-agent")) {
                inStarGroup = (lastWasAgent && inStarGroup) || value.equals("*");
                lastWasAgent = true;
                continue;
            }
            lastWasAgent = false;
            if (inStarGroup && (key.equals("disallow") || key.equals("allow")) && !value.isEmpty()) {
                rules.add(new Rule(value, key.equals("allow")));
            }
        }
        return new RobotsRules(rules);
    }

    boolean isAllowed(String path) {
        Rule best = null;
        for (Rule r : rules) {
            if (path.startsWith(r.prefix()) && (best == null || r.prefix().length() > best.prefix().length())) {
                best = r;
            }
        }
        return best == null || best.allow();
    }
}
