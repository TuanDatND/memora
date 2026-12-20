package com.tuandatswe.memora.gateway.ratelimit;

import com.tuandatswe.memora.gateway.config.GatewayProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;

@Slf4j
@Service
public class RedisRateLimiterService {

    private static final long WINDOW_SECONDS = 60L;

    private static final DefaultRedisScript<Long> INCREMENT_WINDOW_SCRIPT = new DefaultRedisScript<>(
            """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            end
            return current
            """,
            Long.class
    );

    private final StringRedisTemplate redisTemplate;
    private final GatewayProperties properties;
    private final Clock clock;

    @Autowired
    public RedisRateLimiterService(StringRedisTemplate redisTemplate, GatewayProperties properties) {
        this(redisTemplate, properties, Clock.systemUTC());
    }

    RedisRateLimiterService(StringRedisTemplate redisTemplate, GatewayProperties properties, Clock clock) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.clock = clock;
    }

    public RateLimitDecision check(String userId) {
        long limit = properties.rateLimit().requestsPerMinute();
        if (!properties.rateLimit().enabled() || limit <= 0) {
            return new RateLimitDecision(true, limit, limit, 0);
        }

        long epochSecond = clock.instant().getEpochSecond();
        long epochMinute = epochSecond / WINDOW_SECONDS;
        long secondsRemainingInWindow = WINDOW_SECONDS - (epochSecond % WINDOW_SECONDS);
        String key = rateLimitKey(userId, epochMinute);

        try {
            Long currentCount = redisTemplate.execute(
                    INCREMENT_WINDOW_SCRIPT,
                    List.of(key),
                    String.valueOf(WINDOW_SECONDS)
            );
            long count = currentCount != null ? currentCount : 1L;
            boolean allowed = count <= limit;
            long remaining = Math.max(0L, limit - count);
            return new RateLimitDecision(allowed, limit, remaining, allowed ? 0L : secondsRemainingInWindow);
        } catch (Exception ex) {
            log.warn("Redis rate limiter unavailable for userId={} — failing open: {}", userId, ex.getMessage());
            return new RateLimitDecision(true, limit, limit, 0);
        }
    }

    String rateLimitKey(String userId, long epochMinute) {
        return "gw:rl:" + userId + ":" + epochMinute;
    }
}
