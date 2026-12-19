package com.tuandatswe.memora.gateway.routing;

import com.tuandatswe.memora.gateway.config.GatewayProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RouteResolverTest {

    private RouteResolver resolver;

    @BeforeEach
    void setUp() {
        GatewayProperties props = new GatewayProperties(
                "http://knowledge-api:8081/",
                "http://chat-service:8082/",
                new GatewayProperties.AuthProperties(false, "dev"),
                new GatewayProperties.RateLimitProperties(true, 60)
        );
        resolver = new RouteResolver(props);
    }

    @Test
    void shouldRouteWorkspacesAndDocumentsToKnowledgeApi() {
        assertThat(resolver.resolveUpstreamBaseUrl("/api/v1/workspaces"))
                .contains("http://knowledge-api:8081");
        assertThat(resolver.resolveUpstreamBaseUrl("/api/v1/workspaces/ws-1/documents/upload-url"))
                .contains("http://knowledge-api:8081");
        assertThat(resolver.resolveUpstreamBaseUrl("/api/v1/workspaces/ws-1/documents/doc-1/confirm"))
                .contains("http://knowledge-api:8081");
    }

    @Test
    void shouldRouteConversationsAndMessagesToChatService() {
        assertThat(resolver.resolveUpstreamBaseUrl("/api/v1/workspaces/ws-1/conversations"))
                .contains("http://chat-service:8082");
        assertThat(resolver.resolveUpstreamBaseUrl("/api/v1/conversations/conv-1/messages"))
                .contains("http://chat-service:8082");
    }

    @Test
    void shouldNeverRouteInternalOrUnknownPaths() {
        assertThat(resolver.resolveUpstreamBaseUrl("/internal/v1/workspaces/ws-1/search")).isEmpty();
        assertThat(resolver.resolveUpstreamBaseUrl("/api/v2/unknown")).isEmpty();
    }
}
