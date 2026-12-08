package com.seogeo.crawl;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * SSRF protection: users submit arbitrary URLs, so the crawler must not reach
 * internal networks or cloud metadata endpoints. Known gap: DNS rebinding between
 * this check and the actual connect; closing it needs a custom resolver.
 */
final class HostGuard {

    private final boolean allowPrivate;
    private final java.util.Set<String> allowedHosts;

    HostGuard(boolean allowPrivate) {
        this(allowPrivate, java.util.List.of());
    }

    /** allowedHosts: exact host names that may resolve to a private address (e.g. the bundled demo site). */
    HostGuard(boolean allowPrivate, java.util.List<String> allowedHosts) {
        this.allowPrivate = allowPrivate;
        this.allowedHosts = java.util.Set.copyOf(allowedHosts);
    }

    void check(URI uri) {
        if (allowPrivate || (uri.getHost() != null
                && allowedHosts.contains(uri.getHost().toLowerCase(java.util.Locale.ROOT)))) {
            return;
        }
        try {
            for (InetAddress addr : InetAddress.getAllByName(uri.getHost())) {
                if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()
                        || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
                    throw new IllegalArgumentException("Refusing to crawl private address: " + uri.getHost());
                }
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Unknown host: " + uri.getHost());
        }
    }
}
