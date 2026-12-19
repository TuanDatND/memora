package com.tuandatswe.memora.gateway.routing;

import java.net.URI;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import static org.springframework.util.SerializationUtils.serialize;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import com.tuandatswe.memora.gateway.security.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequiredArgsConstructor
public class GatewayProxyController {

    private final RouteResolver routeResolver;
    private final PrincipalResolver principalResolver;
    private final RestClient proxyRestClient;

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
