package com.tuandatswe.memora.gateway.ratelimit;

import com.tuandatswe.memora.gateway.config.GatewayProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisRateLimiterServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private RedisRateLimiterService rateLimiter;
    private Clock fixedClock;

    @BeforeEach
    void setUp() {
        // 2026-12-18T10:00:15Z -> epochMinute = 29961000, remaining in minute = 45s
        fixedClock = Clock.fixed(Instant.parse("2026-12-18T10:00:15Z"), ZoneOffset.UTC);
        GatewayProperties props = new GatewayProperties(
                "http://localhost:8081",
                "http://localhost:8082",
                new GatewayProperties.AuthProperties(false, "dev"),
                new GatewayProperties.RateLimitProperties(true, 5)
        );
        rateLimiter = new RedisRateLimiterService(redisTemplate, props, fixedClock);
    }

    @Test
    void shouldAllowRequestWithinPerMinuteLimit() {
        long epochMinute = fixedClock.instant().getEpochSecond() / 60L;
        String expectedKey = "gw:rl:user-1:" + epochMinute;

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60")))
                .thenReturn(3L);

        RateLimitDecision decision = rateLimiter.check("user-1");

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.limit()).isEqualTo(5L);
        assertThat(decision.remaining()).isEqualTo(2L);
        assertThat(decision.retryAfterSeconds()).isZero();
    }

    @Test
    void shouldRejectRequestWithRetryAfterWhenLimitExceeded() {
        long epochMinute = fixedClock.instant().getEpochSecond() / 60L;
        String expectedKey = "gw:rl:user-1:" + epochMinute;

        when(redisTemplate.execute(any(RedisScript.class), eq(List.of(expectedKey)), eq("60")))
                .thenReturn(6L);

        RateLimitDecision decision = rateLimiter.check("user-1");

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.remaining()).isZero();
        assertThat(decision.retryAfterSeconds()).isEqualTo(45L);
    }

    @Test
    void shouldFailOpenWhenRedisThrowsException() {
        when(redisTemplate.execute(any(RedisScript.class), any(), eq("60")))
                .thenThrow(new RuntimeException("Redis down"));

        RateLimitDecision decision = rateLimiter.check("user-1");

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.remaining()).isEqualTo(5L);
    }
}
