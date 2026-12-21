package com.tuandatswe.memora.processor.embedding;

import com.tuandatswe.memora.processor.config.OllamaProperties;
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

class OllamaEmbeddingProviderTest {

    @Test
    void shouldBatchEmbedDocumentsViaOllamaEmbedEndpoint() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:11434");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient client = builder.build();

        server.expect(requestTo("http://localhost:11434/api/embed"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"embeddings\":[[0.1,0.2],[0.3,0.4]]}",
                        MediaType.APPLICATION_JSON
                ));

        OllamaEmbeddingProvider provider = new OllamaEmbeddingProvider(
                client,
                new OllamaProperties("http://localhost:11434", "nomic-embed-text", 32)
        );

        List<float[]> vectors = provider.embedDocuments(List.of("chunk 1", "chunk 2"));

        server.verify();
        assertThat(provider.modelName()).isEqualTo("nomic-embed-text");
        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0)).containsExactly(0.1f, 0.2f);
        assertThat(vectors.get(1)).containsExactly(0.3f, 0.4f);
    }

    @Test
    void shouldBeConditionallyActivatedOnlyWhenProviderIsOllama() {
        ConditionalOnProperty annotation = OllamaEmbeddingProvider.class.getAnnotation(ConditionalOnProperty.class);
        assertThat(annotation).isNotNull();
        assertThat(annotation.name()).containsExactly("memora.ai.embedding-provider");
        assertThat(annotation.havingValue()).isEqualTo("ollama");
    }
}
