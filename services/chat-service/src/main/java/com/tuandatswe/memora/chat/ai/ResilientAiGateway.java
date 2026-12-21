package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.ResilienceProperties;
import com.tuandatswe.memora.chat.retrieval.RetrievedChunk;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

@Slf4j
@Component
public class ResilientAiGateway {

    private final QueryEmbeddingProvider embeddingProvider;
    private final LlmProvider llmProvider;
    private final CircuitBreaker embeddingCircuitBreaker;
    private final TimeLimiter embeddingTimeLimiter;
    private final CircuitBreaker llmCircuitBreaker;
    private final TimeLimiter llmTimeLimiter;
    private final TimeLimiter llmStreamTimeLimiter;
    private final ExecutorService executor;
    private final MeterRegistry meterRegistry;

    public ResilientAiGateway(
            QueryEmbeddingProvider embeddingProvider,
            LlmProvider llmProvider,
            ResilienceProperties properties,
            MeterRegistry meterRegistry
    ) {
        this.embeddingProvider = embeddingProvider;
        this.llmProvider = llmProvider;
        this.meterRegistry = meterRegistry;

        CircuitBreakerConfig cbConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(properties.slidingWindowSize())
                .minimumNumberOfCalls(properties.minimumNumberOfCalls())
                .failureRateThreshold(properties.failureRateThreshold())
                .waitDurationInOpenState(Duration.ofSeconds(properties.waitDurationInOpenStateSeconds()))
                .permittedNumberOfCallsInHalfOpenState(properties.permittedCallsInHalfOpenState())
                .build();

        this.embeddingCircuitBreaker = CircuitBreaker.of("gemini-embedding", cbConfig);
        this.llmCircuitBreaker = CircuitBreaker.of("gemini-llm", cbConfig);

        this.embeddingTimeLimiter = TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(properties.embeddingTimeoutSeconds()))
                .cancelRunningFuture(true)
                .build());

        this.llmTimeLimiter = TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(properties.llmTimeoutSeconds()))
                .cancelRunningFuture(true)
                .build());

        long streamTimeoutSeconds = Math.max(properties.llmTimeoutSeconds() * 4, 60L);
        this.llmStreamTimeLimiter = TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(streamTimeoutSeconds))
                .cancelRunningFuture(true)
                .build());

        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public List<Double> embedQuery(String question) {
        try {
            return executeWithResilience(
                    embeddingCircuitBreaker,
                    embeddingTimeLimiter,
                    () -> embeddingProvider.embedQuery(question)
            );
        } catch (CallNotPermittedException ex) {
            log.warn("Embedding circuit breaker is OPEN: {}", ex.getMessage());
            throw new IllegalStateException("Embedding service is temporarily unavailable (circuit open)", ex);
        } catch (Exception ex) {
            log.error("Embedding call failed", ex);
            throw new IllegalStateException("Embedding service failed: " + ex.getMessage(), ex);
        }
    }

    public LlmResult generateAnswerWithFallback(
            String systemPrompt,
            String userPrompt,
            List<RetrievedChunk> chunks
    ) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String providerTag = llmProvider.modelName() != null ? llmProvider.modelName() : "unknown";
        String statusTag = "success";
        try {
            String answer = executeWithResilience(
                    llmCircuitBreaker,
                    llmTimeLimiter,
                    () -> llmProvider.generateAnswer(systemPrompt, userPrompt)
            );
            return new LlmResult(answer, llmProvider.modelName(), false);
        } catch (CallNotPermittedException ex) {
            statusTag = "circuit_open";
            log.warn("LLM circuit breaker is OPEN — returning retrieved-snippets fallback");
            return new LlmResult(buildFallbackAnswer(chunks), "fallback", true);
        } catch (Exception ex) {
            statusTag = "fallback";
            log.warn("LLM call failed ({}) — returning retrieved-snippets fallback", ex.getMessage());
            return new LlmResult(buildFallbackAnswer(chunks), "fallback", true);
        } finally {
            sample.stop(Timer.builder("rag.llm.request.duration")
                    .description("Duration of LLM answer generation calls")
                    .tag("provider", providerTag)
                    .tag("status", statusTag)
                    .register(meterRegistry));
        }
    }

    public LlmResult streamAnswerWithFallback(
            String systemPrompt,
            String userPrompt,
            List<RetrievedChunk> chunks,
            Consumer<String> onDelta
    ) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String providerTag = llmProvider.modelName() != null ? llmProvider.modelName() : "unknown";
        String statusTag = "success";
        AtomicBoolean emitted = new AtomicBoolean(false);
        StringBuffer collected = new StringBuffer();
        try {
            String answer = executeWithResilience(
                    llmCircuitBreaker,
                    llmStreamTimeLimiter,
                    () -> llmProvider.streamAnswer(systemPrompt, userPrompt, delta -> {
                        if (delta != null && !delta.isEmpty()) {
                            emitted.set(true);
                            collected.append(delta);
                            onDelta.accept(delta);
                        }
                    })
            );
            String finalAnswer = (answer != null && !answer.isBlank()) ? answer : collected.toString().trim();
            return new LlmResult(finalAnswer, llmProvider.modelName(), false);
        } catch (CallNotPermittedException ex) {
            statusTag = "circuit_open";
            log.warn("LLM circuit breaker is OPEN — streaming retrieved-snippets fallback");
            String fallback = buildFallbackAnswer(chunks);
            onDelta.accept(fallback);
            return new LlmResult(fallback, "fallback", true);
        } catch (Exception ex) {
            statusTag = "fallback";
            log.warn("LLM streaming call failed ({}) — falling back", ex.getMessage());
            if (!emitted.get()) {
                String fallback = buildFallbackAnswer(chunks);
                onDelta.accept(fallback);
                return new LlmResult(fallback, "fallback", true);
            }
            return new LlmResult(collected.toString().trim(), "fallback", true);
        } finally {
            sample.stop(Timer.builder("rag.llm.request.duration")
                    .description("Duration of LLM answer generation calls")
                    .tag("provider", providerTag)
                    .tag("status", statusTag)
                    .register(meterRegistry));
        }
    }

    public CircuitBreaker.State llmCircuitState() {
        return llmCircuitBreaker.getState();
    }

    private <T> T executeWithResilience(
            CircuitBreaker circuitBreaker,
            TimeLimiter timeLimiter,
            Callable<T> supplier
    ) throws Exception {
        Callable<T> timedCall = TimeLimiter.decorateFutureSupplier(
                timeLimiter,
                () -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return supplier.call();
                    } catch (RuntimeException ex) {
                        throw ex;
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                }, executor)
        );
        return CircuitBreaker.decorateCallable(circuitBreaker, timedCall).call();
    }

    private String buildFallbackAnswer(List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        sb.append("Dịch vụ AI (LLM) hiện đang tạm thời gián đoạn hoặc quá tải. ")
                .append("Dưới đây là các đoạn tài liệu liên quan nhất tìm được trong workspace để bạn tham khảo trực tiếp:\n");
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk chunk = chunks.get(i);
            String pageInfo = chunk.pageNumber() != null ? " (trang " + chunk.pageNumber() + ")" : "";
            sb.append('[').append(i + 1).append("] ")
                    .append(chunk.fileName())
                    .append(pageInfo)
                    .append('\n');
        }
        return sb.toString().trim();
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public record LlmResult(
            String answer,
            String modelUsed,
            boolean fallbackUsed
    ) {
    }
}
