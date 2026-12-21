package com.tuandatswe.memora.chat.cache;

import com.tuandatswe.memora.chat.config.CacheProperties;
import com.tuandatswe.memora.chat.conversation.dto.Citation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QaCacheServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    private ObjectMapper objectMapper;
    private QaCacheService cacheService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        cacheService = new QaCacheService(redisTemplate, objectMapper, new CacheProperties(true, 10));
    }

    @Test
    void shouldNormalizeQuestionConsistentlyForCacheKey() {
        UUID wsId = UUID.randomUUID();

        String key1 = cacheService.answerKey(wsId, "1", "  How   does Kafka work? ");
        String key2 = cacheService.answerKey(wsId, "1", "how does kafka work?");
        String keyV2 = cacheService.answerKey(wsId, "2", "how does kafka work?");

        assertThat(key1).isEqualTo(key2);
        assertThat(key1).startsWith("rag:qa:" + wsId + ":1:");
        assertThat(keyV2).isNotEqualTo(key1);
    }

    @Test
    void shouldReturnCachedAnswerOnHitAndWriteWithConfiguredTtl() {
        UUID wsId = UUID.randomUUID();
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get("rag:ws:" + wsId + ":ver")).thenReturn("3");

        CachedAnswer cached = new CachedAnswer(
                "Kafka uses partitions [1].",
                List.of(new Citation(1, UUID.randomUUID(), "guide.pdf", 2, "Partitions...", "Partitions split a Kafka topic into ordered logs.")),
                "gemini-2.5-flash"
        );
        String expectedKey = cacheService.answerKey(wsId, "3", "What are Kafka partitions?");
        String json = objectMapper.writeValueAsString(cached);

        cacheService.put(wsId, "What are Kafka partitions?", cached);
        verify(valueOps).set(eq(expectedKey), eq(json), eq(Duration.ofMinutes(10)));

        when(valueOps.get(expectedKey)).thenReturn(json);
        Optional<CachedAnswer> hit = cacheService.get(wsId, "  what  are kafka partitions? ");

        assertThat(hit).isPresent();
        assertThat(hit.get().answer()).isEqualTo("Kafka uses partitions [1].");
        assertThat(hit.get().citations()).hasSize(1);
    }

    @Test
    void shouldIncrementWorkspaceVersionInO1OnInvalidation() {
        UUID wsId = UUID.randomUUID();
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment("rag:ws:" + wsId + ":ver")).thenReturn(2L);

        long nextVer = cacheService.invalidateWorkspace(wsId);

        assertThat(nextVer).isEqualTo(2L);
        verify(valueOps).increment("rag:ws:" + wsId + ":ver");
    }

    @Test
    void shouldFailOpenWhenRedisIsUnavailable() {
        UUID wsId = UUID.randomUUID();
        when(redisTemplate.opsForValue()).thenThrow(new RuntimeException("Connection refused"));

        assertThat(cacheService.get(wsId, "hello")).isEmpty();
        cacheService.put(wsId, "hello", new CachedAnswer("a", List.of(), "m"));
        assertThat(cacheService.invalidateWorkspace(wsId)).isZero();
    }
}
