package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.ResilienceProperties;
import com.tuandatswe.memora.chat.retrieval.RetrievedChunk;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResilientAiGatewayTest {

    @Mock
    private QueryEmbeddingProvider embeddingProvider;

    @Mock
    private LlmProvider llmProvider;

    private SimpleMeterRegistry meterRegistry;
    private ResilientAiGateway gateway;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        ResilienceProperties props = new ResilienceProperties(
                1L,   // llmTimeoutSeconds = 1s for fast timeout test
                1L,   // embeddingTimeoutSeconds
                4,    // slidingWindowSize
                2,    // minimumNumberOfCalls
                50.0f,// failureRateThreshold
                30L,  // waitDurationInOpenStateSeconds
                1     // permittedCallsInHalfOpenState
        );
        gateway = new ResilientAiGateway(embeddingProvider, llmProvider, props, meterRegistry);
    }

    @AfterEach
    void tearDown() {
        gateway.shutdown();
    }

    @Test
    void shouldReturnLlmAnswerWhenProviderSucceeds() {
        when(llmProvider.generateAnswer("sys", "user")).thenReturn("Kafka uses partitions [1].");
        when(llmProvider.modelName()).thenReturn("gemini-2.5-flash");

        ResilientAiGateway.LlmResult result = gateway.generateAnswerWithFallback("sys", "user", sampleChunks());

        assertThat(result.fallbackUsed()).isFalse();
        assertThat(result.modelUsed()).isEqualTo("gemini-2.5-flash");
        assertThat(result.answer()).isEqualTo("Kafka uses partitions [1].");
        assertThat(meterRegistry.timer("rag.llm.request.duration", "provider", "gemini-2.5-flash", "status", "success").count())
                .isEqualTo(1L);
    }

    @Test
    void shouldOpenCircuitBreakerAndShortCircuitAfterRepeatedFailures() {
        when(llmProvider.generateAnswer(anyString(), anyString()))
                .thenThrow(new RuntimeException("503 Service Unavailable"));

        List<RetrievedChunk> chunks = sampleChunks();

        // Call 1 & 2 fail -> minimumNumberOfCalls (2) reached with 100% failure -> circuit OPENS
        ResilientAiGateway.LlmResult r1 = gateway.generateAnswerWithFallback("sys", "u1", chunks);
        ResilientAiGateway.LlmResult r2 = gateway.generateAnswerWithFallback("sys", "u2", chunks);

        assertThat(r1.fallbackUsed()).isTrue();
        assertThat(r1.modelUsed()).isEqualTo("fallback");
        assertThat(r1.answer()).contains("architecture.pdf").contains("trang 4");
        assertThat(r2.fallbackUsed()).isTrue();
        assertThat(gateway.llmCircuitState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Call 3 must be short-circuited without hitting llmProvider again
        ResilientAiGateway.LlmResult r3 = gateway.generateAnswerWithFallback("sys", "u3", chunks);
        assertThat(r3.fallbackUsed()).isTrue();
        verify(llmProvider, times(2)).generateAnswer(anyString(), anyString());
    }

    @Test
    void shouldTriggerTimeLimiterFallbackWhenLlmHangs() {
        when(llmProvider.generateAnswer(anyString(), anyString())).thenAnswer(inv -> {
            Thread.sleep(2500);
            return "too late";
        });

        ResilientAiGateway.LlmResult result = gateway.generateAnswerWithFallback("sys", "slow", sampleChunks());

        assertThat(result.fallbackUsed()).isTrue();
        assertThat(result.modelUsed()).isEqualTo("fallback");
        assertThat(result.answer()).contains("architecture.pdf");
    }

    @Test
    void shouldStreamLlmAnswerAndEmitDeltas() {
        when(llmProvider.modelName()).thenReturn("gemini-2.5-flash");
        when(llmProvider.streamAnswer(anyString(), anyString(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> {
                    java.util.function.Consumer<String> onDelta = inv.getArgument(2);
                    onDelta.accept("Kafka ");
                    onDelta.accept("streams [1].");
                    return "Kafka streams [1].";
                });

        java.util.List<String> deltas = new java.util.ArrayList<>();
        ResilientAiGateway.LlmResult result = gateway.streamAnswerWithFallback(
                "sys", "user", sampleChunks(), deltas::add
        );

        assertThat(result.fallbackUsed()).isFalse();
        assertThat(result.modelUsed()).isEqualTo("gemini-2.5-flash");
        assertThat(result.answer()).isEqualTo("Kafka streams [1].");
        assertThat(deltas).containsExactly("Kafka ", "streams [1].");
    }

    @Test
    void shouldEmitFallbackDeltaWhenStreamFailsBeforeFirstToken() {
        when(llmProvider.streamAnswer(anyString(), anyString(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new RuntimeException("503 Service Unavailable"));

        java.util.List<String> deltas = new java.util.ArrayList<>();
        ResilientAiGateway.LlmResult result = gateway.streamAnswerWithFallback(
                "sys", "user", sampleChunks(), deltas::add
        );

        assertThat(result.fallbackUsed()).isTrue();
        assertThat(result.modelUsed()).isEqualTo("fallback");
        assertThat(deltas).hasSize(1);
        assertThat(deltas.getFirst()).contains("architecture.pdf");
    }

    private List<RetrievedChunk> sampleChunks() {
        return List.of(new RetrievedChunk(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "architecture.pdf",
                4,
                "Kafka partitions allow horizontal scaling.",
                0.032
        ));
    }
}
