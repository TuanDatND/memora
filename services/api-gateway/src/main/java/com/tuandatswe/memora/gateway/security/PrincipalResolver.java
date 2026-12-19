package com.tuandatswe.memora.gateway.security;

import com.tuandatswe.memora.gateway.config.GatewayProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PrincipalResolver {

    private final GatewayProperties properties;

    public String resolveTrustedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt && jwt.getSubject() != null) {
            return jwt.getSubject();
        }
        if (!properties.auth().enabled()) {
            return properties.auth().devOwnerId();
        }
        throw new IllegalStateException("Authenticated JWT subject is missing");
    }
}
