package com.tuandatswe.memora.knowledge.document.service;

import com.tuandatswe.memora.knowledge.common.InvalidRequestException;
import com.tuandatswe.memora.knowledge.config.MinioProperties;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.http.Method;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class MinioStorageService {

    private final MinioClient minioClient;
    private final MinioClient presignMinioClient;
    private final MinioProperties minioProperties;

    public MinioStorageService(
            @Qualifier("minioClient") MinioClient minioClient,
            @Qualifier("presignMinioClient") MinioClient presignMinioClient,
            MinioProperties minioProperties
    ) {
        this.minioClient = minioClient;
        this.presignMinioClient = presignMinioClient;
        this.minioProperties = minioProperties;
    }

    public String generatePresignedPutUrl(String storageKey) {
        try {
            return presignMinioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.PUT)
                            .bucket(minioProperties.bucket())
                            .object(storageKey)
                            .expiry(minioProperties.presignedExpiryMinutes(), TimeUnit.MINUTES)
                            .build()
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate presigned upload URL", ex);
        }
    }

    public String generatePresignedGetUrl(String storageKey, String contentType) {
        try {
            Map<String, String> queryParams = new HashMap<>();
            queryParams.put("response-content-disposition", "inline");
            if (contentType != null && !contentType.isBlank()) {
                queryParams.put("response-content-type", contentType);
            }
            return presignMinioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.GET)
                            .bucket(minioProperties.bucket())
                            .object(storageKey)
                            .expiry(minioProperties.presignedExpiryMinutes(), TimeUnit.MINUTES)
                            .extraQueryParams(queryParams)
                            .build()
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate presigned view URL", ex);
        }
    }

    public StatObjectResponse statObject(String storageKey) {
        try {
            return minioClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(minioProperties.bucket())
                            .object(storageKey)
                            .build()
            );
        } catch (Exception ex) {
            throw new InvalidRequestException("Uploaded file not found in storage for key: " + storageKey);
        }
    }

    public int presignedExpirySeconds() {
        return minioProperties.presignedExpiryMinutes() * 60;
    }
}
