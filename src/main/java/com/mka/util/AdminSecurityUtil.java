package com.mka.util;

import com.mka.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;

public final class AdminSecurityUtil {

    private AdminSecurityUtil() {
    }

    public static String extractAdminEmail(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new UnauthorizedException("Admin authentication is required");
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof UserDetails userDetails) {
            return userDetails.getUsername();
        }
        if (principal instanceof String principalString && !principalString.isBlank() && !"anonymousUser".equals(principalString)) {
            return principalString;
        }
        String name = authentication.getName();
        if (name != null && !name.isBlank() && !"anonymousUser".equals(name)) {
            return name;
        }
        throw new UnauthorizedException("Valid admin principal is required");
    }
}
