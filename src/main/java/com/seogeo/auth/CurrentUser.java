package com.seogeo.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Reads the caller's identity from the validated JWT.
 * Services take tenantId explicitly; controllers resolve it here.
 */
@Component
public class CurrentUser {

    public static final String TENANT_CLAIM = "tid";

    public UUID tenantId() {
        return UUID.fromString(jwt().getToken().getClaimAsString(TENANT_CLAIM));
    }

    public UUID userId() {
        return UUID.fromString(jwt().getToken().getSubject());
    }

    private JwtAuthenticationToken jwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token) {
            return token;
        }
        throw new IllegalStateException("No JWT authentication in context");
    }
}
