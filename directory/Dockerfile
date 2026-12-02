# ── Stage 1: build the jar ────────────────────────────────────────────────────
FROM gradle:9.9.3-jdk25 AS builder
WORKDIR /app
COPY . .
USER root
ENV GRADLE_OPTS="-Xmx512m -XX:MaxMetaspaceSize=384m"
RUN gradle bootJar --no-daemon --no-build-cache

# ── Stage 2: run (no shell tools needed beyond the JRE) ─────────────────────
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
COPY --from=builder /app/build/libs/*.jar app.jar
# Not root inside the container
RUN addgroup -S directory && adduser -S directory -G directory
USER directory
EXPOSE 8090
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:8090/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
