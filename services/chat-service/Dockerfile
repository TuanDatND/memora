# Build from monorepo root:
#   docker build -f services/chat-service/Dockerfile -t memora/chat-service:local .
FROM eclipse-temurin:25-jdk-alpine AS builder
WORKDIR /workspace

COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY libs/common-events ./libs/common-events
COPY services/chat-service ./services/chat-service
COPY services/api-gateway/build.gradle.kts ./services/api-gateway/build.gradle.kts
COPY services/knowledge-api/build.gradle.kts ./services/knowledge-api/build.gradle.kts
COPY services/document-processor/build.gradle.kts ./services/document-processor/build.gradle.kts

RUN chmod +x gradlew && ./gradlew :services:chat-service:bootJar --no-daemon -x test

FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
COPY --from=builder /workspace/services/chat-service/build/libs/*-SNAPSHOT.jar /app/app.jar
RUN chown appuser:appgroup /app/app.jar

USER appuser
EXPOSE 8082

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
