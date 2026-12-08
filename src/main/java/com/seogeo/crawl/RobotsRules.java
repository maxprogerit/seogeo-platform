package com.seogeo.crawl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * robots.txt support: Allow/Disallow prefixes, longest match wins.
 * A bot uses the group naming it; if none does, the "*" group.
 * Wildcards (* and $ inside paths) are not supported yet.
 */
public final class RobotsRules {

    private record Rule(String prefix, boolean allow) {
    }

    private record Group(List<String> agents, List<Rule> rules) {
    }

    private final List<Group> groups;
    private final List<String> sitemaps;

    private RobotsRules(List<Group> groups, List<String> sitemaps) {
        this.groups = groups;
        this.sitemaps = sitemaps;
    }

    public static RobotsRules allowAll() {
        return new RobotsRules(List.of(), List.of());
    }

    public static RobotsRules parse(String robotsTxt) {
        List<Group> groups = new ArrayList<>();
        List<String> sitemaps = new ArrayList<>();
        Group current = null;
        boolean lastWasAgent = false;
        for (String raw : robotsTxt.split("\\R")) {
            String line = raw.contains("#") ? raw.substring(0, raw.indexOf('#')) : raw;
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            switch (key) {
                case "user-agent" -> {
                    if (current == null || !lastWasAgent) {
                        current = new Group(new ArrayList<>(), new ArrayList<>());
                        groups.add(current);
                    }
                    current.agents().add(value.toLowerCase(Locale.ROOT));
                    lastWasAgent = true;
                }
                case "allow", "disallow" -> {
                    lastWasAgent = false;
                    if (current != null && !value.isEmpty()) {
                        current.rules().add(new Rule(value, key.equals("allow")));
                    }
                }
                case "sitemap" -> {
                    lastWasAgent = false;
                    if (!value.isEmpty()) {
                        sitemaps.add(value);
                    }
                }
                default -> lastWasAgent = false;
            }
        }
        return new RobotsRules(groups, sitemaps);
    }

    /** Rules for generic crawlers ("*" group). */
    public boolean isAllowed(String path) {
        return isAllowed("*", path);
    }

    public boolean isAllowed(String botToken, String path) {
        List<Rule> rules = rulesFor(botToken.toLowerCase(Locale.ROOT));
        Rule best = null;
        for (Rule r : rules) {
            if (path.startsWith(r.prefix()) && (best == null || r.prefix().length() > best.prefix().length())) {
                best = r;
            }
        }
        return best == null || best.allow();
    }

    public List<String> sitemaps() {
        return sitemaps;
    }

    private List<Rule> rulesFor(String bot) {
        if (!bot.equals("*")) {
            List<Rule> specific = new ArrayList<>();
            for (Group g : groups) {
                if (g.agents().contains(bot)) {
                    specific.addAll(g.rules());
                }
            }
            if (!specific.isEmpty() || groups.stream().anyMatch(g -> g.agents().contains(bot))) {
                return specific;
            }
        }
        List<Rule> star = new ArrayList<>();
        for (Group g : groups) {
            if (g.agents().contains("*")) {
                star.addAll(g.rules());
            }
        }
        return star;
    }
}
