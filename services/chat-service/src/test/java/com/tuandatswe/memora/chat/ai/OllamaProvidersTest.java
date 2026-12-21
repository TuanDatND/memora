package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.OllamaProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OllamaProvidersTest {

    @Test
    void shouldEmbedQueryViaOllamaEmbedEndpoint() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:11434");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("http://localhost:11434/api/embed"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"embeddings\":[[0.25,-0.5,0.75]]}", MediaType.APPLICATION_JSON));

        OllamaQueryEmbeddingProvider provider = new OllamaQueryEmbeddingProvider(
                builder.build(),
                new OllamaProperties("http://localhost:11434", "nomic-embed-text", "llama3.2")
        );

        List<Double> vector = provider.embedQuery("What is RRF?");

        server.verify();
        assertThat(vector).containsExactly(0.25, -0.5, 0.75);
    }

    @Test
    void shouldGenerateAnswerViaOllamaChatEndpoint() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:11434");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("http://localhost:11434/api/chat"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"message\":{\"role\":\"assistant\",\"content\":\"  RRF combines ranks [1].  \"}}",
                        MediaType.APPLICATION_JSON
                ));

        OllamaLlmProvider provider = new OllamaLlmProvider(
                builder.build(),
                new OllamaProperties("http://localhost:11434", "nomic-embed-text", "llama3.2")
        );

        String answer = provider.generateAnswer("system prompt", "user prompt");

        server.verify();
        assertThat(provider.modelName()).isEqualTo("llama3.2");
        assertThat(answer).isEqualTo("RRF combines ranks [1].");
    }

    @Test
    void shouldStreamAnswerViaOllamaChatEndpoint() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:11434");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String ndjson = "{\"message\":{\"role\":\"assistant\",\"content\":\"RRF \"},\"done\":false}\n"
                + "{\"message\":{\"role\":\"assistant\",\"content\":\"combines ranks [1].\"},\"done\":false}\n"
                + "{\"message\":{\"role\":\"assistant\",\"content\":\"\"},\"done\":true}\n";

        server.expect(requestTo("http://localhost:11434/api/chat"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(ndjson, MediaType.APPLICATION_NDJSON));

        OllamaLlmProvider provider = new OllamaLlmProvider(
                builder.build(),
                new OllamaProperties("http://localhost:11434", "nomic-embed-text", "llama3.2")
        );

        java.util.List<String> deltas = new java.util.ArrayList<>();
        String full = provider.streamAnswer("system prompt", "user prompt", deltas::add);

        server.verify();
        assertThat(deltas).containsExactly("RRF ", "combines ranks [1].");
        assertThat(full).isEqualTo("RRF combines ranks [1].");
    }

    @Test
    void shouldSwitchProvidersViaMemoraAiProviderProperty() {
        ConditionalOnProperty gemini = GeminiLlmProvider.class.getAnnotation(ConditionalOnProperty.class);
        ConditionalOnProperty ollama = OllamaLlmProvider.class.getAnnotation(ConditionalOnProperty.class);

        assertThat(gemini.havingValue()).isEqualTo("gemini");
        assertThat(gemini.matchIfMissing()).isTrue();
        assertThat(ollama.havingValue()).isEqualTo("ollama");
        assertThat(ollama.matchIfMissing()).isFalse();
    }
}
