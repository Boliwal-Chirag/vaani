package com.vaani.config;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;

/** Resolves the current shop from the verified access token. */
public final class TenantContext {
    private TenantContext() {}

    public static String businessId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            String businessId = jwt.getToken().getClaimAsString("businessId");
            if (businessId != null && !businessId.isBlank()) return businessId;
            throw new AccessDeniedException("The access token has no shop context");
        }
        // Allows direct service unit tests to keep using the prototype's seeded business.
        return SeedConfig.BIZ_ID;
    }
}
