package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.OllamaProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

@Component
@ConditionalOnProperty(name = "memora.ai.chat-provider", havingValue = "ollama")
public class OllamaLlmProvider implements LlmProvider {

    private final RestClient ollamaRestClient;
    private final OllamaProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OllamaLlmProvider(
            @Qualifier("ollamaRestClient") RestClient ollamaRestClient,
            OllamaProperties properties
    ) {
        this.ollamaRestClient = ollamaRestClient;
        this.properties = properties;
    }

    @Override
    public String modelName() {
        return properties.chatModel();
    }

    @Override
    public String generateAnswer(String systemPrompt, String userPrompt) {
        OllamaChatRequest request = new OllamaChatRequest(
                properties.chatModel(),
                false,
                List.of(
                        new ChatMessage("system", systemPrompt),
                        new ChatMessage("user", userPrompt)
                )
        );

        OllamaChatResponse response = ollamaRestClient.post()
                .uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(OllamaChatResponse.class);

        if (response == null || response.message() == null || response.message().content() == null) {
            throw new IllegalStateException("Unexpected response from Ollama /api/chat API");
        }
        return response.message().content().trim();
    }

    @Override
    public String streamAnswer(String systemPrompt, String userPrompt, Consumer<String> onDelta) {
        OllamaChatRequest request = new OllamaChatRequest(
                properties.chatModel(),
                true,
                List.of(
                        new ChatMessage("system", systemPrompt),
                        new ChatMessage("user", userPrompt)
                )
        );

        return ollamaRestClient.post()
                .uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange((req, res) -> {
                    if (res.getStatusCode().isError()) {
                        throw new IllegalStateException(
                                "Ollama /api/chat stream returned status " + res.getStatusCode().value()
                        );
                    }
                    StringBuilder fullText = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(res.getBody(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            String trimmed = line.trim();
                            if (trimmed.isEmpty()) {
                                continue;
                            }
                            OllamaStreamChunk chunk = objectMapper.readValue(trimmed, OllamaStreamChunk.class);
                            if (chunk != null && chunk.message() != null && chunk.message().content() != null) {
                                String delta = chunk.message().content();
                                if (!delta.isEmpty()) {
                                    fullText.append(delta);
                                    onDelta.accept(delta);
                                }
                            }
                            if (chunk != null && Boolean.TRUE.equals(chunk.done())) {
                                break;
                            }
                        }
                    }
                    return fullText.toString().trim();
                });
    }

    private record OllamaChatRequest(
            String model,
            boolean stream,
            List<ChatMessage> messages
    ) {
    }

    private record ChatMessage(String role, String content) {
    }

    private record OllamaChatResponse(ChatMessage message) {
    }

    private record OllamaStreamChunk(ChatMessage message, Boolean done) {
    }
}
