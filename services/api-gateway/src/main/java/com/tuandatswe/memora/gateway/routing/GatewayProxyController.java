package com.tuandatswe.memora.gateway.routing;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import static org.springframework.util.SerializationUtils.serialize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.tuandatswe.memora.gateway.security.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
public class GatewayProxyController {

    private final RouteResolver routeResolver;
    private final PrincipalResolver principalResolver;
    private final RestClient proxyRestClient;
    private final RestClient sseProxyRestClient;

    public GatewayProxyController(
            RouteResolver routeResolver,
            PrincipalResolver principalResolver,
            @Qualifier("proxyRestClient") RestClient proxyRestClient,
            @Qualifier("sseProxyRestClient") RestClient sseProxyRestClient
    ) {
        this.routeResolver = routeResolver;
        this.principalResolver = principalResolver;
        this.proxyRestClient = proxyRestClient;
        this.sseProxyRestClient = sseProxyRestClient;
    }

    @PostMapping("/api/v1/conversations/{conversationId}/messages/stream")
    public ResponseEntity<StreamingResponseBody> forwardSse(
            HttpServletRequest request,
            @RequestBody(required = false) byte[] body
    ) {
        String path = request.getRequestURI();
        Optional<String> upstreamOpt = routeResolver.resolveUpstreamBaseUrl(path);
        if (upstreamOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        String query = request.getQueryString();
        String targetUrl = upstreamOpt.get() + path + (query != null && !query.isBlank() ? "?" + query : "");
        String verifiedUserId = principalResolver.resolveTrustedUserId();

        RestClient.RequestBodySpec spec = sseProxyRestClient.post()
                .uri(URI.create(targetUrl))
                .headers(headers -> {
                    copySafeHeaders(request, headers, verifiedUserId);
                    headers.set(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE);
                });

        if (body != null && body.length > 0) {
            spec.body(body);
        }

        StreamingResponseBody stream = outputStream -> {
            try {
                spec.exchange((req, res) -> {
                    if (res.getStatusCode().isError()) {
                        String msg = "Upstream returned HTTP " + res.getStatusCode().value();
                        String errEvent = "event: error\ndata: {\"message\":\"" + msg + "\"}\n\n";
                        outputStream.write(errEvent.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        outputStream.flush();
                        return null;
                    }
                    byte[] buffer = new byte[1024];
                    try (InputStream in = res.getBody()) {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            outputStream.write(buffer, 0, read);
                            outputStream.flush();
                        }
                    } catch (IOException ex) {
                        log.debug("SSE proxy stream closed for {}: {}", targetUrl, ex.getMessage());
                    }
                    return null;
                });
            } catch (Exception ex) {
                log.error("Gateway SSE proxy failed for POST {}: {}", targetUrl, ex.getMessage());
                String errEvent = "event: error\ndata: {\"message\":\"Upstream service unavailable\"}\n\n";
                outputStream.write(errEvent.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                outputStream.flush();
            }
        };

        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(stream);
    }

    @RequestMapping("/api/v1/**")
    public ResponseEntity<byte[]> forward(
            HttpServletRequest request,
            @RequestBody(required = false) byte[] body
    ) {
        String path = request.getRequestURI();
        Optional<String> upstreamOpt = routeResolver.resolveUpstreamBaseUrl(path);
        if (upstreamOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        String query = request.getQueryString();
        String targetUrl = upstreamOpt.get() + path + (query != null && !query.isBlank() ? "?" + query : "");
        String verifiedUserId = principalResolver.resolveTrustedUserId();

        HttpMethod method = HttpMethod.valueOf(request.getMethod());
        RestClient.RequestBodySpec spec = proxyRestClient.method(method)
                .uri(URI.create(targetUrl))
                .headers(headers -> copySafeHeaders(request, headers, verifiedUserId));

        if (body != null && body.length > 0 && acceptsBody(method)) {
            spec.body(body);
        }

        try {
            return spec.exchange((req, res) -> {
                byte[] responseBody = res.getBody().readAllBytes();
                HttpHeaders responseHeaders = new HttpHeaders();
                MediaType contentType = res.getHeaders().getContentType();
                if (contentType != null) {
                    responseHeaders.setContentType(contentType);
                }
                return new ResponseEntity<>(responseBody, responseHeaders, res.getStatusCode());
            });
        } catch (Exception ex) {
            log.error("Gateway proxy failed for {} {}: {}", method, targetUrl, ex.getMessage());
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_GATEWAY,
                    "Upstream service unavailable"
            );
            problem.setTitle("Bad Gateway");
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(serialize(problem));
        }
    }

    private void copySafeHeaders(HttpServletRequest incoming, HttpHeaders outgoing, String verifiedUserId) {
        String contentType = incoming.getHeader(HttpHeaders.CONTENT_TYPE);
        if (contentType != null) {
            outgoing.set(HttpHeaders.CONTENT_TYPE, contentType);
        }
        String accept = incoming.getHeader(HttpHeaders.ACCEPT);
        if (accept != null) {
            outgoing.set(HttpHeaders.ACCEPT, accept);
        }
        String idempotencyKey = incoming.getHeader("X-Idempotency-Key");
        if (idempotencyKey != null) {
            outgoing.set("X-Idempotency-Key", idempotencyKey);
        }
        // Never trust client-supplied X-Owner-Id; always overwrite with gateway-verified principal
        outgoing.set("X-Owner-Id", verifiedUserId);
    }

    private boolean acceptsBody(HttpMethod method) {
        return method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH;
    }
}
