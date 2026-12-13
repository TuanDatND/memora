package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentUploadedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.annotation.RetryableTopic;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DocumentUploadedListenerTest {

    @Mock
    private DocumentIndexingService indexingService;

    private ObjectMapper objectMapper;
    private DocumentUploadedListener listener;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        listener = new DocumentUploadedListener(indexingService, objectMapper);
    }

    @Test
    void shouldConfigureRetryableTopicWithNonRetryableExclusionsAndDltSuffix() throws NoSuchMethodException {
        Method method = DocumentUploadedListener.class.getMethod("onDocumentUploaded", String.class);
        RetryableTopic retryable = method.getAnnotation(RetryableTopic.class);

        assertThat(retryable).isNotNull();
        assertThat(retryable.dltTopicSuffix()).isEqualTo(".dlt");
        assertThat(retryable.exclude()).contains(NonRetryableIndexingException.class, JacksonException.class);
    }

    @Test
    void shouldPublishFailedEventWhenDltHandlerReceivesValidEnvelope() {
        DocumentUploadedPayload payload = new DocumentUploadedPayload(
                UUID.randomUUID(), UUID.randomUUID(), 1L, "ws/doc/bad.pdf", "application/pdf", "bad.pdf"
        );
        String rawJson = objectMapper.writeValueAsString(
                EventEnvelope.of(DocumentUploadedPayload.EVENT_TYPE, payload)
        );

        listener.onDocumentUploadedDlt(rawJson, "document.uploaded.dlt", "Failed to parse PDF");

        verify(indexingService).publishFailed(payload, "Failed to parse PDF");
    }

    @Test
    void shouldIgnoreMalformedJsonInDltHandlerWithoutThrowing() {
        listener.onDocumentUploadedDlt("{invalid-json", "document.uploaded.dlt", "Malformed payload");

        verifyNoInteractions(indexingService);
    }
}
