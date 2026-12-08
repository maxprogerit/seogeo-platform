package com.seogeo.crawl;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

public final class UrlUtils {

    private static final Set<String> SKIP_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico", ".pdf", ".zip", ".mp4", ".mp3",
            ".css", ".js", ".xml", ".json", ".woff", ".woff2", ".ttf", ".doc", ".docx", ".xls", ".xlsx");

    private UrlUtils() {
    }

    /** Parses an absolute http(s) URL, or returns null. */
    public static URI parseHttp(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            URI u = new URI(s.trim());
            String scheme = u.getScheme();
            if (scheme == null || u.getHost() == null) {
                return null;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            return scheme.equals("http") || scheme.equals("https") ? u : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Canonical form used for de-duplication: lowercase host, no fragment, no default port, "/" for empty path. */
    public static String normalize(URI u) {
        String scheme = u.getScheme().toLowerCase(Locale.ROOT);
        int port = u.getPort();
        if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
            port = -1;
        }
        String path = u.getRawPath() == null || u.getRawPath().isEmpty() ? "/" : u.getRawPath();
        StringBuilder sb = new StringBuilder(scheme).append("://").append(u.getHost().toLowerCase(Locale.ROOT));
        if (port != -1) {
            sb.append(':').append(port);
        }
        sb.append(path);
        if (u.getRawQuery() != null && !u.getRawQuery().isEmpty()) {
            sb.append('?').append(u.getRawQuery());
        }
        return sb.toString();
    }

    /** example.nl and www.example.nl are treated as one site. */
    public static boolean sameSite(String hostA, String hostB) {
        return hostA != null && hostB != null && stripWww(hostA).equalsIgnoreCase(stripWww(hostB));
    }

    private static String stripWww(String host) {
        return host.regionMatches(true, 0, "www.", 0, 4) ? host.substring(4) : host;
    }

    /** Comparison key ignoring scheme and "www.": http/https and www/non-www variants match. */
    public static String comparisonKey(String url) {
        URI u = parseHttp(url);
        if (u == null) {
            return url;
        }
        String n = normalize(u);
        String rest = n.substring(n.indexOf("://") + 3);
        return rest.regionMatches(true, 0, "www.", 0, 4) ? rest.substring(4) : rest;
    }

    public static boolean looksLikeAsset(URI u) {
        String path = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
        int dot = path.lastIndexOf('.');
        return dot > path.lastIndexOf('/') && SKIP_EXTENSIONS.contains(path.substring(dot));
    }
}
