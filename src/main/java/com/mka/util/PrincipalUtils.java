package com.mka.util;

import com.mka.config.UserPrincipal;
import org.springframework.security.core.userdetails.UserDetails;

import java.security.Principal;

public final class PrincipalUtils {

    private PrincipalUtils() {
    }

    public static String resolveUsername(Object principalObj) {
        if (principalObj instanceof UserPrincipal userPrincipal) {
            return userPrincipal.getUsername();
        } else if (principalObj instanceof UserDetails userDetails) {
            return userDetails.getUsername();
        } else if (principalObj instanceof Principal principal) {
            return principal.getName();
        } else if (principalObj instanceof String str && !str.isBlank() && !"anonymousUser".equalsIgnoreCase(str.trim())) {
            return str.trim();
        }
        return null;
    }
}
