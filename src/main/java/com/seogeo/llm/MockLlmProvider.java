package com.seogeo.llm;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Offline stand-in for OpenAI ({@code app.llm.provider=mock}): answers every schema the platform uses with
 * plausible, valid output built from the request itself, so the whole product can be demoed and developed
 * without an API key. Token counts are estimated (4 chars per token) so cost tracking still shows realistic
 * numbers. This is not an AI: texts are templates, and the UI shows a "simulated AI" banner.
 */
@Component
@ConditionalOnProperty(value = "app.llm.provider", havingValue = "mock")
public class MockLlmProvider implements LlmProvider {

    private static final Pattern PAGE = Pattern.compile("<page url=\"([^\"]+)\" title=\"([^\"]*)\">\\n(.*?)\\n</page>",
            Pattern.DOTALL);
    private static final Pattern PHONE = Pattern.compile("\\+?\\d[\\d ()-]{7,}\\d");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
    private static final Pattern LINK_CANDIDATE = Pattern.compile("^- (https?://\\S+)", Pattern.MULTILINE);
    private static final Pattern BRAND_JSON = Pattern.compile("<brand_profile>\\n(.*?)\\n</brand_profile>", Pattern.DOTALL);
    private static final Pattern KEYWORD = Pattern.compile("^Target keyword: (.+)$", Pattern.MULTILINE);
    private static final Pattern IN_CITY = Pattern.compile("\\bin ([A-Z][a-z]+(?: [A-Z][a-z]+)?)");
    private static final List<String> FILLER_BRANDS = List.of("CityFix Services", "ProHome Repairs", "QuickServe Pros",
            "HandyHero", "Metro Experts", "BlueLine Services");

    private final LlmProperties props;
    private final JsonMapper json;
    private final JdbcTemplate jdbc;

    public MockLlmProvider(LlmProperties props, JsonMapper json, JdbcTemplate jdbc) {
        this.props = props;
        this.json = json;
        this.jdbc = jdbc;
    }

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public LlmResponse complete(LlmRequest req) {
        long start = System.currentTimeMillis();
        String user = req.messages().stream().filter(m -> m.role().equals("user")).map(LlmRequest.Message::content)
                .findFirst().orElse("");
        String content = switch (req.isStructured() ? req.schemaName() : "") {
            case "brand_profile" -> brandProfile(user);
            case "content_draft" -> contentDraft(user, req.messages().size() > 1);
            case "content_review" -> contentReview(user);
            case "geo_prompts" -> geoPrompts(user);
            case "" -> geoAnswer(req, user);
            default -> throw new LlmException("Mock provider has no answer for schema " + req.schemaName(), false);
        };
        pause(req.isStructured() ? 400 : 60);
        int inChars = (req.system() == null ? 0 : req.system().length())
                + req.messages().stream().mapToInt(m -> m.content().length()).sum();
        String model = req.model() != null ? req.model() : props.model();
        return new LlmResponse(content, model, Math.max(1, inChars / 4), Math.max(1, content.length() / 4),
                BigDecimal.ZERO, System.currentTimeMillis() - start);
    }

    // ------------------------------------------------------------------ brand profile

    private String brandProfile(String user) {
        record Pg(String url, String title, String text) {
        }
        List<Pg> pages = new ArrayList<>();
        Matcher m = PAGE.matcher(user);
        while (m.find()) {
            pages.add(new Pg(m.group(1), m.group(2), m.group(3)));
        }
        if (pages.isEmpty()) {
            throw new LlmException("Mock provider: no pages in the request", false);
        }
        String all = pages.stream().map(Pg::text).collect(Collectors.joining("\n"));
        Pg home = pages.getFirst();
        String[] titleParts = home.title().split("\\s+[|–—-]\\s+");
        String business = titleParts[titleParts.length - 1].trim();
        if (business.isBlank()) {
            business = home.url().replaceAll("https?://(www\\.)?", "").replaceAll("[/.].*", "");
        }
        String city = mostFrequent(IN_CITY, all);

        List<Map<String, Object>> services = new ArrayList<>();
        for (Pg p : pages.subList(1, pages.size())) {
            String lower = (p.url() + " " + p.title()).toLowerCase(Locale.ROOT);
            if (lower.matches(".*(contact|about|over-ons|privacy|blog|vacature|jobs).*")) {
                continue;
            }
            services.add(Map.of("name", p.title().split("\\s+[|–—-]\\s+")[0].trim(),
                    "description", firstSentence(p.text()), "sourceUrl", p.url()));
        }
        List<Map<String, Object>> usps = new ArrayList<>();
        for (Pg p : pages) {
            for (String sentence : p.text().split("(?<=[.!?])\\s+")) {
                if (usps.size() < 4 && sentence.length() < 160 && sentence.toLowerCase(Locale.ROOT)
                        .matches(".*(guarantee|warranty|24/7|years|within|certified|garantie|binnen|jaar).*")) {
                    usps.add(Map.of("claim", sentence.trim(), "sourceUrl", p.url()));
                }
            }
        }
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("businessName", business);
        profile.put("summary", firstSentence(home.text()));
        profile.put("language", language(all));
        profile.put("toneOfVoice", Map.of("description", "Friendly, direct and practical", "formality", "informal",
                "addressesReaderAs", "informal_you", "traits", List.of("direct", "helpful", "reassuring")));
        profile.put("services", services);
        profile.put("targetAudiences", List.of(Map.of("name", "Homeowners" + (city == null ? "" : " in " + city),
                "needs", List.of("fast help", "clear prices", "reliable work"))));
        profile.put("usps", usps);
        profile.put("serviceArea", Map.of("isLocalBusiness", city != null,
                "primaryLocation", city == null ? "" : city, "areas", city == null ? List.of() : List.of(city)));
        profile.put("contact", contact(all));
        profile.put("competitorsMentioned", List.of());
        profile.put("missingInformation", all.matches("(?s).*(€|\\$|price|prijs).*") ? List.of() : List.of("prices"));
        return json.writeValueAsString(profile);
    }

    private Map<String, Object> contact(String text) {
        Map<String, Object> c = new LinkedHashMap<>();
        Matcher phone = PHONE.matcher(text);
        Matcher email = EMAIL.matcher(text);
        c.put("phone", phone.find() ? phone.group().trim() : null);
        c.put("email", email.find() ? email.group() : null);
        c.put("address", null);
        return c;
    }

    // ------------------------------------------------------------------ content

    private String contentDraft(String user, boolean revision) {
        JsonNode brand = brandOf(user);
        String business = brand.path("businessName").asString("");
        String city = brand.path("serviceArea").path("primaryLocation").asString("");
        Matcher km = KEYWORD.matcher(user);
        String keyword = km.find() ? km.group(1).trim() : "our services";
        String kw = capitalize(city.isBlank() ? keyword
                : keyword.replaceAll("(?i)\\b" + Pattern.quote(city) + "\\b", Matcher.quoteReplacement(city)));
        List<String> links = new ArrayList<>();
        Matcher lm = LINK_CANDIDATE.matcher(user);
        while (lm.find() && links.size() < 3) {
            links.add(lm.group(1));
        }
        Random rnd = new Random(keyword.hashCode() * 31L + (revision ? 7 : 0));

        String title = kw + " | " + business;
        if (title.length() > 60) {
            title = kw.length() > 60 ? kw.substring(0, 60) : kw;
        }
        String meta = kw + (city.isBlank() || keyword.toLowerCase(Locale.ROOT).contains(city.toLowerCase(Locale.ROOT))
                ? "" : " in " + city) + "? " + business + " helps you quickly with clear advice, honest prices and work "
                + "you can rely on.";
        if (meta.length() > 160) {
            meta = meta.substring(0, 157) + "...";
        }

        List<String> sections = new ArrayList<>(List.of("What to expect", "How we work", "Why customers choose "
                + business, "Costs and planning", "Good to know before you start"));
        StringBuilder body = new StringBuilder("<p>Looking for " + keyword + "? " + sentence(rnd, keyword, business)
                + " " + sentence(rnd, keyword, business) + "</p>");
        for (int i = 0; i < sections.size(); i++) {
            body.append("<h2>").append(sections.get(i)).append("</h2>");
            for (int para = 0; para < 2; para++) {
                body.append("<p>");
                for (int s = 0; s < 4; s++) {
                    body.append(sentence(rnd, keyword, business)).append(' ');
                }
                body.append("</p>");
            }
            if (i == 2 && !links.isEmpty()) {
                body.append("<p>Read more about our ")
                        .append(links.stream().map(u -> "<a href=\"" + u + "\">" + linkText(u) + "</a>")
                                .collect(Collectors.joining(" and ")))
                        .append(".</p>");
            }
        }
        List<Map<String, String>> faq = List.of(
                Map.of("question", "How quickly can you help with " + keyword + "?",
                        "answer", "Usually the same or the next working day. Call us and we plan it right away."),
                Map.of("question", "What does " + keyword + " cost?",
                        "answer", "That depends on the job. You get a clear quote before we start, without surprises."),
                Map.of("question", "Do you give a guarantee?",
                        "answer", "Yes. If something is not right after our work, we come back and fix it."),
                Map.of("question", "Which areas do you cover?",
                        "answer", city.isBlank() ? "Contact us to check your address." : city + " and the surrounding area."));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("title", title);
        d.put("metaDescription", meta);
        d.put("slug", keyword);
        d.put("h1", kw + (city.isBlank() || keyword.toLowerCase(Locale.ROOT).contains(city.toLowerCase(Locale.ROOT))
                ? "" : " in " + city));
        d.put("bodyHtml", body.toString());
        d.put("faq", faq);
        return json.writeValueAsString(d);
    }

    private static final String[] OPENERS = {"In practice", "Most of the time", "For many customers", "Often",
            "In our experience", "Every week", "Before anything else", "Step by step", "From the first call",
            "On site", "Afterwards", "Just as important"};
    private static final String[] MIDDLES = {"we first look at what is really going on", "we explain the options in plain words",
            "we agree on a price before the work starts", "we bring the right parts so one visit is enough",
            "we keep the place clean and tidy", "we tell you honestly when a repair is not worth it",
            "we plan the job around your schedule", "we check the result together with you",
            "we document what we did so you know what to expect", "we look for the cause, not just the symptom",
            "we give practical tips to prevent the problem next time", "we answer questions without jargon"};
    private static final String[] ENDINGS = {"so there are no surprises", "which saves time and money",
            "because that is how trust is built", "so you can get on with your day",
            "and that is why people call us again", "which keeps the job simple", "so the fix lasts",
            "and we stand behind our work"};

    private static String sentence(Random rnd, String keyword, String business) {
        String core = OPENERS[rnd.nextInt(OPENERS.length)] + ", " + MIDDLES[rnd.nextInt(MIDDLES.length)] + ", "
                + ENDINGS[rnd.nextInt(ENDINGS.length)] + ".";
        return switch (rnd.nextInt(5)) {
            case 0 -> core.replaceFirst(", ", " with " + keyword + ", ");
            case 1 -> core + " That is what " + business + " is known for.";
            default -> core;
        };
    }

    private String contentReview(String user) {
        int score = 7 + Math.floorMod(user.hashCode(), 3);
        return json.writeValueAsString(Map.of("brandFitScore", score, "toneIssues", List.of(),
                "unsupportedClaims", List.of(), "otherIssues", score == 7
                        ? List.of("Some sentences are generic; add a concrete local example.") : List.of(),
                "verdict", "PASS", "revisionInstructions", ""));
    }

    // ------------------------------------------------------------------ GEO

    private String geoPrompts(String user) {
        JsonNode brand = brandOf(user);
        String city = brand.path("serviceArea").path("primaryLocation").asString("");
        String where = city.isBlank() ? "near me" : "in " + city;
        List<Map<String, String>> out = new ArrayList<>();
        for (JsonNode s : brand.path("services")) {
            String svc = s.path("name").asString("").toLowerCase(Locale.ROOT);
            out.add(Map.of("text", "best " + svc + " " + where, "intent", "best_in_area"));
            out.add(Map.of("text", "how much does " + svc + " cost " + where, "intent", "price"));
        }
        out.add(Map.of("text", "can you recommend a reliable company " + where + " with good reviews", "intent", "trust"));
        out.add(Map.of("text", "who can help me today with an urgent problem at home " + where, "intent", "problem"));
        return json.writeValueAsString(Map.of("prompts", out.subList(0, Math.min(10, out.size()))));
    }

    /** Simulates an assistant's answer: a short list of businesses, sometimes including the tracked one. */
    private String geoAnswer(LlmRequest req, String prompt) {
        List<Map<String, Object>> brands = req.tenantId() == null ? List.of() : jdbc.queryForList(
                "SELECT name, is_own AS own, domain FROM geo_brands WHERE tenant_id = ? ORDER BY own DESC, name", req.tenantId());
        Random rnd = new Random(prompt.hashCode() ^ System.nanoTime());
        // Each question has its own "true" chance that the assistant knows the business.
        double ownChance = 0.15 + 0.7 * (Math.floorMod(prompt.hashCode(), 100) / 100.0);
        List<String> names = new ArrayList<>();
        String ownDomain = null;
        String ownName = null;
        for (Map<String, Object> b : brands) {
            boolean own = Boolean.TRUE.equals(b.get("own"));
            if (own) {
                ownDomain = (String) b.get("domain");
                ownName = stripSuffix((String) b.get("name"));
            }
            if (rnd.nextDouble() < (own ? ownChance : 0.6)) {
                names.add(own ? stripSuffix((String) b.get("name")) : (String) b.get("name"));
            }
        }
        List<String> fillers = new ArrayList<>(FILLER_BRANDS);
        Collections.shuffle(fillers, rnd);
        names.addAll(fillers.subList(0, 1 + rnd.nextInt(2)));
        Collections.shuffle(names, rnd);
        StringBuilder sb = new StringBuilder("Here are a few options people often recommend:\n\n");
        for (int i = 0; i < names.size(); i++) {
            sb.append(i + 1).append(". **").append(names.get(i)).append("** – ")
                    .append(List.of("known for quick response times.", "good reviews for friendly service.",
                            "transparent pricing.", "experienced and well rated.").get(rnd.nextInt(4)));
            if (ownDomain != null && names.get(i).equals(ownName)
                    && rnd.nextBoolean()) {
                sb.append(" (https://").append(ownDomain).append("/)");
            }
            sb.append('\n');
        }
        sb.append("\nCheck recent reviews and ask for a quote before you decide.");
        return sb.toString();
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode brandOf(String user) {
        Matcher m = BRAND_JSON.matcher(user);
        return m.find() ? json.readTree(m.group(1)) : json.readTree("{}");
    }

    private static String stripSuffix(String name) {
        return name.replaceAll("(?i)[\\s,]+(b\\.?v\\.?|gmbh|ltd\\.?|inc\\.?|llc|d\\.?o\\.?o\\.?)$", "").trim();
    }

    private static String mostFrequent(Pattern p, String text) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Set<String> stop = new LinkedHashSet<>(List.of("The", "Our", "Your", "This", "Contact"));
        Matcher m = p.matcher(text);
        while (m.find()) {
            if (!stop.contains(m.group(1))) {
                counts.merge(m.group(1), 1, Integer::sum);
            }
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    private static String firstSentence(String text) {
        String t = text.strip().replaceAll("\\s+", " ");
        int end = t.indexOf(". ");
        String s = end > 20 ? t.substring(0, end + 1) : t;
        return s.length() > 200 ? s.substring(0, 197) + "..." : (s.isBlank() ? "No description found." : s);
    }

    private static String language(String text) {
        String t = " " + text.toLowerCase(Locale.ROOT) + " ";
        int nl = count(t, " de ") + count(t, " het ") + count(t, " een ") + count(t, " je ");
        int en = count(t, " the ") + count(t, " and ") + count(t, " you ") + count(t, " with ");
        int de = count(t, " der ") + count(t, " und ") + count(t, " sie ") + count(t, " mit ");
        return nl > en && nl > de ? "nl" : de > en ? "de" : "en";
    }

    private static int count(String hay, String needle) {
        int n = 0;
        for (int i = hay.indexOf(needle); i >= 0; i = hay.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String linkText(String url) {
        String path = url.replaceAll("https?://[^/]+", "").replaceAll("/$", "");
        return path.isEmpty() ? "homepage" : path.substring(path.lastIndexOf('/') + 1).replace('-', ' ');
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
