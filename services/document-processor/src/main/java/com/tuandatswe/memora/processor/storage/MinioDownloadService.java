package com.tuandatswe.memora.processor.storage;

import com.tuandatswe.memora.processor.config.ProcessorProperties;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.InputStream;

@Service
@RequiredArgsConstructor
public class MinioDownloadService {

    private final MinioClient minioClient;
    private final ProcessorProperties.MinioProperties minioProperties;

    public byte[] download(String storageKey) {
        try (InputStream in = minioClient.getObject(
                GetObjectArgs.builder()
                        .bucket(minioProperties.bucket())
                        .object(storageKey)
                        .build()
        )) {
            return in.readAllBytes();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to download object from MinIO: " + storageKey, ex);
        }
    }
}
