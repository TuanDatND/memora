# Build from monorepo root:
#   docker build -f services/knowledge-api/Dockerfile -t memora/knowledge-api:local .
FROM eclipse-temurin:25-jdk-alpine AS builder
WORKDIR /workspace

COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY libs/common-events ./libs/common-events
COPY services/knowledge-api ./services/knowledge-api
COPY services/api-gateway/build.gradle.kts ./services/api-gateway/build.gradle.kts
COPY services/document-processor/build.gradle.kts ./services/document-processor/build.gradle.kts
COPY services/chat-service/build.gradle.kts ./services/chat-service/build.gradle.kts

RUN chmod +x gradlew && ./gradlew :services:knowledge-api:bootJar --no-daemon -x test

FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
COPY --from=builder /workspace/services/knowledge-api/build/libs/*-SNAPSHOT.jar /app/app.jar
RUN chown appuser:appgroup /app/app.jar

USER appuser
EXPOSE 8081

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
