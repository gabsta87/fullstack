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
# su-exec: the entrypoint drops root before starting the application
RUN apk add --no-cache ffmpeg su-exec \
    && addgroup -S venus && adduser -S venus -G venus
WORKDIR /app
COPY --from=builder /app/build/libs/*.jar app.jar
COPY --chmod=755 docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

# Media storage directories (mounted as volumes)
RUN mkdir -p /var/serv-media /var/serv-private && chown venus:venus /var/serv-media /var/serv-private

EXPOSE 8080
# Not root inside the container: the application (and ffmpeg, which reads untrusted videos) runs as venus
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]