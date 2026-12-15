package com.tuandatswe.memora.knowledge;

import com.tuandatswe.memora.events.DocumentUploadedPayload;
import com.tuandatswe.memora.events.KafkaTopics;
import com.tuandatswe.memora.knowledge.document.dto.CreateUploadUrlRequest;
import com.tuandatswe.memora.knowledge.document.dto.CreateUploadUrlResponse;
import com.tuandatswe.memora.knowledge.document.entity.DocumentStatus;
import com.tuandatswe.memora.knowledge.document.repository.DocumentRepository;
import com.tuandatswe.memora.knowledge.document.service.DocumentService;
import com.tuandatswe.memora.knowledge.document.service.MinioStorageService;
import com.tuandatswe.memora.knowledge.outbox.entity.OutboxEvent;
import com.tuandatswe.memora.knowledge.outbox.entity.OutboxStatus;
import com.tuandatswe.memora.knowledge.outbox.relay.OutboxRelayService;
import com.tuandatswe.memora.knowledge.outbox.repository.OutboxEventRepository;
import com.tuandatswe.memora.knowledge.outbox.service.OutboxService;
import com.tuandatswe.memora.knowledge.workspace.dto.CreateWorkspaceRequest;
import com.tuandatswe.memora.knowledge.workspace.service.WorkspaceService;
import io.minio.StatObjectResponse;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "memora.outbox.relay-enabled=false",
        "memora.outbox.batch-size=5",
        "memora.outbox.max-retries=2"
})
@Testcontainers
class OutboxRelayIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private WorkspaceService workspaceService;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxService outboxService;

    @Autowired
    private OutboxRelayService outboxRelayService;

    @MockitoBean
    private MinioStorageService minioStorageService;

    @MockitoBean
    private KafkaTemplate<String, String> kafkaTemplate;

    @BeforeEach
    void cleanOutbox() {
        outboxEventRepository.deleteAll();
    }

    @Test
    void shouldCommitDocumentAndOutboxAtomicallyThenRelayToKafka() {
        UUID ownerId = UUID.randomUUID();
        UUID workspaceId = workspaceService.create(ownerId, new CreateWorkspaceRequest("Outbox WS")).id();

        when(minioStorageService.generatePresignedPutUrl(anyString())).thenReturn("http://minio/presigned");
        when(minioStorageService.presignedExpirySeconds()).thenReturn(600);

        CreateUploadUrlResponse upload = documentService.requestUploadUrl(
                workspaceId, ownerId, new CreateUploadUrlRequest("spec.pdf", "application/pdf", 2048L)
        );

        StatObjectResponse stat = mock(StatObjectResponse.class);
        when(stat.size()).thenReturn(2048L);
        when(minioStorageService.statObject(upload.storageKey())).thenReturn(stat);

        // 1. Confirm upload -> commits Document(PENDING) + OutboxEvent(PENDING) without direct Kafka call
        documentService.confirmUpload(workspaceId, upload.documentId(), ownerId);

        assertThat(documentRepository.findById(upload.documentId()))
                .isPresent()
                .get()
                .extracting(doc -> doc.getStatus())
                .isEqualTo(DocumentStatus.PENDING);

        List<OutboxEvent> pending = outboxEventRepository.findAllByAggregateIdOrderByCreatedAtAsc(upload.documentId());
        assertThat(pending).hasSize(1);
        assertThat(pending.getFirst().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(pending.getFirst().getTopic()).isEqualTo(KafkaTopics.DOCUMENT_UPLOADED);
        assertThat(pending.getFirst().getPartitionKey()).isEqualTo(upload.documentId().toString());
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());

        // 2. Relay batch -> publishes to Kafka and transitions row to PUBLISHED
        RecordMetadata metadata = new RecordMetadata(new TopicPartition(KafkaTopics.DOCUMENT_UPLOADED, 2), 0L, 10, 0L, 0, 0);
        SendResult<String, String> sendResult = new SendResult<>(
                new ProducerRecord<>(KafkaTopics.DOCUMENT_UPLOADED, upload.documentId().toString(), "{}"),
                metadata
        );
        when(kafkaTemplate.send(eq(KafkaTopics.DOCUMENT_UPLOADED), eq(upload.documentId().toString()), anyString()))
                .thenReturn(CompletableFuture.completedFuture(sendResult));

        int publishedCount = outboxRelayService.relayBatch();
        assertThat(publishedCount).isEqualTo(1);

        OutboxEvent relayed = outboxEventRepository.findById(pending.getFirst().getId()).orElseThrow();
        assertThat(relayed.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(relayed.getPublishedAt()).isNotNull();
    }

    @Test
    void shouldMarkOutboxEventFailedAfterMaxRetriesWhenKafkaFails() {
        OutboxEvent event = new OutboxEvent(
                UUID.randomUUID(),
                "DOCUMENT",
                UUID.randomUUID(),
                KafkaTopics.DOCUMENT_UPLOADED,
                "doc-key",
                DocumentUploadedPayload.EVENT_TYPE,
                "{\"eventType\":\"DOCUMENT_UPLOADED\"}",
                java.time.Instant.now()
        );
        outboxEventRepository.saveAndFlush(event);

        CompletableFuture<SendResult<String, String>> failedFuture =
                CompletableFuture.failedFuture(new RuntimeException("Kafka broker unavailable"));
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(failedFuture);

        // Retry 1 -> still PENDING
        assertThat(outboxRelayService.relayBatch()).isZero();
        OutboxEvent afterFirst = outboxEventRepository.findById(event.getId()).orElseThrow();
        assertThat(afterFirst.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(afterFirst.getRetryCount()).isEqualTo(1);
        assertThat(afterFirst.getLastError()).contains("Kafka broker unavailable");

        // Retry 2 (= maxRetries) -> FAILED
        assertThat(outboxRelayService.relayBatch()).isZero();
        OutboxEvent afterSecond = outboxEventRepository.findById(event.getId()).orElseThrow();
        assertThat(afterSecond.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(afterSecond.getRetryCount()).isEqualTo(2);
    }

    @Test
    void shouldRejectEnqueueOutsideActiveTransaction() {
        assertThatThrownBy(() -> outboxService.enqueue(
                "DOCUMENT",
                UUID.randomUUID(),
                KafkaTopics.DOCUMENT_UPLOADED,
                "key",
                DocumentUploadedPayload.EVENT_TYPE,
                "payload"
        )).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void shouldPublishEachOutboxEventExactlyOnceUnderConcurrentRelayWorkers() throws Exception {
        int eventCount = 50;
        int workerCount = 10;
        Instant now = Instant.now();

        List<OutboxEvent> seeded = new ArrayList<>(eventCount);
        for (int i = 0; i < eventCount; i++) {
            UUID aggregateId = UUID.randomUUID();
            seeded.add(new OutboxEvent(
                    UUID.randomUUID(),
                    "DOCUMENT",
                    aggregateId,
                    KafkaTopics.DOCUMENT_UPLOADED,
                    aggregateId.toString(),
                    DocumentUploadedPayload.EVENT_TYPE,
                    "{\"eventType\":\"DOCUMENT_UPLOADED\",\"seq\":" + i + "}",
                    now.plusMillis(i)
            ));
        }
        outboxEventRepository.saveAllAndFlush(seeded);

        ConcurrentLinkedQueue<String> publishedKeys = new ConcurrentLinkedQueue<>();
        when(kafkaTemplate.send(eq(KafkaTopics.DOCUMENT_UPLOADED), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(1);
                    Thread.sleep(5); // simulate broker latency so relay transactions overlap
                    publishedKeys.add(key);
                    RecordMetadata metadata = new RecordMetadata(
                            new TopicPartition(KafkaTopics.DOCUMENT_UPLOADED, 0), 0L, 0, 0L, 0, 0
                    );
                    SendResult<String, String> result = new SendResult<>(
                            new ProducerRecord<>(KafkaTopics.DOCUMENT_UPLOADED, key, "{}"),
                            metadata
                    );
                    return CompletableFuture.completedFuture(result);
                });

        CountDownLatch ready = new CountDownLatch(workerCount);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger totalPublished = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(workerCount)) {
            List<Future<?>> futures = new ArrayList<>(workerCount);
            for (int w = 0; w < workerCount; w++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    while (true) {
                        int count = outboxRelayService.relayBatch();
                        if (count == 0) {
                            break;
                        }
                        totalPublished.addAndGet(count);
                    }
                    return null;
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<?> f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
        }

        // FOR UPDATE SKIP LOCKED must ensure all 50 events are published exactly once with 0 duplicates
        assertThat(totalPublished.get()).isEqualTo(eventCount);
        assertThat(publishedKeys).hasSize(eventCount);
        assertThat(Set.copyOf(publishedKeys)).hasSize(eventCount);
        assertThat(outboxEventRepository.findAll())
                .hasSize(eventCount)
                .allSatisfy(e -> assertThat(e.getStatus()).isEqualTo(OutboxStatus.PUBLISHED));
    }
}
