package com.tuandatswe.memora.chat.cache;

import com.tuandatswe.memora.chat.config.CacheProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class QaCacheService {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final CacheProperties properties;

    public Optional<CachedAnswer> get(UUID workspaceId, String question) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        try {
            String version = currentVersion(workspaceId);
            String key = answerKey(workspaceId, version, question);
            String json = redisTemplate.opsForValue().get(key);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, CachedAnswer.class));
        } catch (Exception ex) {
            log.warn("Redis cache read failed for workspaceId={} — falling back to live RAG: {}",
                    workspaceId, ex.getMessage());
            return Optional.empty();
        }
    }

    public void put(UUID workspaceId, String question, CachedAnswer value) {
        if (!properties.enabled()) {
            return;
        }
        try {
            String version = currentVersion(workspaceId);
            String key = answerKey(workspaceId, version, question);
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, Duration.ofMinutes(properties.ttlMinutes()));
        } catch (Exception ex) {
            log.warn("Redis cache write failed for workspaceId={}: {}", workspaceId, ex.getMessage());
        }
    }

    public long invalidateWorkspace(UUID workspaceId) {
        if (!properties.enabled()) {
            return 0L;
        }
        try {
            Long nextVersion = redisTemplate.opsForValue().increment(versionKey(workspaceId));
            long version = nextVersion != null ? nextVersion : 1L;
            log.info("Invalidated Q&A cache for workspaceId={} (new version={})", workspaceId, version);
            return version;
        } catch (Exception ex) {
            log.warn("Redis cache invalidation failed for workspaceId={}: {}", workspaceId, ex.getMessage());
            return 0L;
        }
    }

    String versionKey(UUID workspaceId) {
        return "rag:ws:" + workspaceId + ":ver";
    }

    String answerKey(UUID workspaceId, String version, String question) {
        return "rag:qa:" + workspaceId + ":" + version + ":" + sha256Hex(normalizeQuestion(question));
    }

    String normalizeQuestion(String question) {
        return question.trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private String currentVersion(UUID workspaceId) {
        String ver = redisTemplate.opsForValue().get(versionKey(workspaceId));
        return (ver == null || ver.isBlank()) ? "1" : ver;
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }
}
