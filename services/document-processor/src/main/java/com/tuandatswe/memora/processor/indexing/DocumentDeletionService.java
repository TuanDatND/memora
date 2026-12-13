package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentDeletedPayload;
import com.tuandatswe.memora.processor.storage.MinioDownloadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentDeletionService {

    private final DocumentChunkRepository chunkRepository;
    private final MinioDownloadService minioDownloadService;

    public void delete(DocumentDeletedPayload payload) {
        log.info("Start deleting documentId={} storageKey={}", payload.documentId(), payload.storageKey());

        int deletedChunks = chunkRepository.deleteChunksAndMarkDeleted(payload.documentId());

        if (payload.storageKey() != null && !payload.storageKey().isBlank()) {
            minioDownloadService.delete(payload.storageKey());
        }

        log.info("Finished deleting documentId={} (removed {} chunks and MinIO object)",
                payload.documentId(), deletedChunks);
    }
}
