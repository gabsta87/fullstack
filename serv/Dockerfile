# ── Stage 1: build the jar ────────────────────────────────────────────────────
# Gradle 9.9 + JDK 25, multi-arch (amd64 NAS + arm64 Mac); check arm64 exists before bumping the patch version
FROM gradle:9.9.3-jdk25 AS builder
WORKDIR /app
COPY . .
USER root

ENV GRADLE_OPTS="-Xmx512m -XX:MaxMetaspaceSize=384m"

RUN gradle bootJar --no-daemon --no-build-cache

# ── Stage 2: run ──────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jre-alpine
# ffmpeg re-encodes uploaded videos and extracts their thumbnails (VideoProcessingService)
RUN apk add --no-cache ffmpeg
WORKDIR /app
COPY --from=builder /app/build/libs/*.jar app.jar

# Media storage directory (mounted as volume)
RUN mkdir -p /var/serv-media /var/serv-private

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]