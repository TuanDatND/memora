package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.GeminiProperties;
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
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(name = "memora.ai.chat-provider", havingValue = "gemini", matchIfMissing = true)
public class GeminiLlmProvider implements LlmProvider {

    private final RestClient geminiRestClient;
    private final GeminiProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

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

    @Override
    public String streamAnswer(String systemPrompt, String userPrompt, Consumer<String> onDelta) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is not configured");
        }

        GenerateRequest request = new GenerateRequest(
                new Content(null, List.of(new Part(systemPrompt))),
                List.of(new Content("user", List.of(new Part(userPrompt))))
        );

        return geminiRestClient.post()
                .uri("/v1beta/models/{model}:streamGenerateContent?alt=sse&key={apiKey}",
                        properties.chatModel(), properties.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .body(request)
                .exchange((req, res) -> {
                    if (res.getStatusCode().isError()) {
                        throw new IllegalStateException(
                                "Gemini streamGenerateContent returned status " + res.getStatusCode().value()
                        );
                    }
                    StringBuilder fullText = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(res.getBody(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            if (!line.startsWith("data:")) {
                                continue;
                            }
                            String payload = line.substring(5).trim();
                            if (payload.isEmpty() || "[DONE]".equals(payload)) {
                                continue;
                            }
                            GenerateResponse chunk = objectMapper.readValue(payload, GenerateResponse.class);
                            if (chunk == null || chunk.candidates() == null || chunk.candidates().isEmpty()) {
                                continue;
                            }
                            Candidate first = chunk.candidates().getFirst();
                            if (first.content() == null || first.content().parts() == null) {
                                continue;
                            }
                            for (Part part : first.content().parts()) {
                                if (part.text() != null && !part.text().isEmpty()) {
                                    fullText.append(part.text());
                                    onDelta.accept(part.text());
                                }
                            }
                        }
                    }
                    return fullText.toString().trim();
                });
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
