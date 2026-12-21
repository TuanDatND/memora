package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.GeminiProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(name = "memora.ai.chat-provider", havingValue = "gemini", matchIfMissing = true)
public class GeminiLlmProvider implements LlmProvider {

    private final RestClient geminiRestClient;
    private final GeminiProperties properties;

    public GeminiLlmProvider(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            GeminiProperties properties
    ) {
        this.geminiRestClient = geminiRestClient;
        this.properties = properties;
    }

    @Override
    public String modelName() {
        return properties.chatModel();
    }

    @Override
    public String generateAnswer(String systemPrompt, String userPrompt) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is not configured");
        }

        GenerateRequest request = new GenerateRequest(
                new Content(null, List.of(new Part(systemPrompt))),
                List.of(new Content("user", List.of(new Part(userPrompt))))
        );

        GenerateResponse response = geminiRestClient.post()
                .uri("/v1beta/models/{model}:generateContent?key={apiKey}", properties.chatModel(), properties.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(GenerateResponse.class);

        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new IllegalStateException("Empty response from Gemini generateContent API");
        }

        Candidate first = response.candidates().getFirst();
        if (first.content() == null || first.content().parts() == null) {
            throw new IllegalStateException("Gemini returned candidate without text parts");
        }

        return first.content().parts().stream()
                .map(Part::text)
                .filter(t -> t != null && !t.isBlank())
                .collect(Collectors.joining("\n"))
                .trim();
    }

    private record GenerateRequest(
            Content system_instruction,
            List<Content> contents
    ) {
    }

    private record Content(
            String role,
            List<Part> parts
    ) {
    }

    private record Part(String text) {
    }

    private record GenerateResponse(List<Candidate> candidates) {
    }

    private record Candidate(Content content) {
    }
}
