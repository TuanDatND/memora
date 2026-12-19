package com.tuandatswe.memora.gateway.routing;

import com.tuandatswe.memora.gateway.config.GatewayProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class RouteResolver {

    private static final Pattern WORKSPACE_CONVERSATIONS_PATTERN =
            Pattern.compile("^/api/v1/workspaces/[^/]+/conversations(?:/.*)?$");

    private final GatewayProperties properties;

    public Optional<String> resolveUpstreamBaseUrl(String requestPath) {
        if (requestPath == null || requestPath.startsWith("/internal/")) {
            return Optional.empty();
        }
        if (requestPath.startsWith("/api/v1/conversations")
                || WORKSPACE_CONVERSATIONS_PATTERN.matcher(requestPath).matches()) {
            return Optional.of(stripTrailingSlash(properties.chatServiceUrl()));
        }
        if (requestPath.startsWith("/api/v1/workspaces")) {
            return Optional.of(stripTrailingSlash(properties.knowledgeApiUrl()));
        }
        return Optional.empty();
    }

    private String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
