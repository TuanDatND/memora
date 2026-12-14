package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentDeletedPayload;
import com.tuandatswe.memora.processor.storage.MinioDownloadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentDeletionServiceTest {

    @Mock
    private DocumentChunkRepository chunkRepository;

    @Mock
    private MinioDownloadService minioDownloadService;

    private DocumentDeletionService deletionService;

    @BeforeEach
    void setUp() {
        deletionService = new DocumentDeletionService(chunkRepository, minioDownloadService);
    }

    @Test
    void shouldDeleteChunksInDbBeforeRemovingMinioObject() {
        UUID docId = UUID.randomUUID();
        UUID wsId = UUID.randomUUID();
        DocumentDeletedPayload payload = new DocumentDeletedPayload(docId, wsId, "ws/doc/guide.pdf");
        when(chunkRepository.deleteChunksAndMarkDeleted(docId)).thenReturn(12);

        deletionService.delete(payload);

        InOrder order = inOrder(chunkRepository, minioDownloadService);
        order.verify(chunkRepository).deleteChunksAndMarkDeleted(docId);
        order.verify(minioDownloadService).delete("ws/doc/guide.pdf");
    }

    @Test
    void shouldSkipMinioDeleteWhenStorageKeyIsBlank() {
        UUID docId = UUID.randomUUID();
        UUID wsId = UUID.randomUUID();
        DocumentDeletedPayload payload = new DocumentDeletedPayload(docId, wsId, "   ");
        when(chunkRepository.deleteChunksAndMarkDeleted(docId)).thenReturn(0);

        deletionService.delete(payload);

        verify(chunkRepository).deleteChunksAndMarkDeleted(docId);
        verify(minioDownloadService, never()).delete("   ");
    }
}
