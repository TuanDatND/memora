package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.OllamaProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
@ConditionalOnProperty(name = "memora.ai.chat-provider", havingValue = "ollama")
public class OllamaLlmProvider implements LlmProvider {

    private final RestClient ollamaRestClient;
    private final OllamaProperties properties;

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
}
