# Build from monorepo root:
#   docker build -f services/api-gateway/Dockerfile -t memora/api-gateway:local .
FROM eclipse-temurin:25-jdk-alpine AS builder
WORKDIR /workspace

COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY libs/common-events ./libs/common-events
COPY services/api-gateway ./services/api-gateway
COPY services/knowledge-api/build.gradle.kts ./services/knowledge-api/build.gradle.kts
COPY services/document-processor/build.gradle.kts ./services/document-processor/build.gradle.kts
COPY services/chat-service/build.gradle.kts ./services/chat-service/build.gradle.kts

RUN chmod +x gradlew && ./gradlew :services:api-gateway:bootJar --no-daemon -x test

FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
COPY --from=builder /workspace/services/api-gateway/build/libs/*-SNAPSHOT.jar /app/app.jar
RUN chown appuser:appgroup /app/app.jar

USER appuser
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
