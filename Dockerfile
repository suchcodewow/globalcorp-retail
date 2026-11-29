# syntax=docker/dockerfile:1
# Globalcorp Retail API. Tests run in the pipeline's Test step, not here.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# Dependencies first, so source edits don't re-download them.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
RUN ./gradlew --no-daemon -q dependencies --configuration runtimeClasspath > /dev/null
COPY src/main src/main
RUN ./gradlew --no-daemon -q installDist

FROM eclipse-temurin:21-jre-alpine
LABEL org.opencontainers.image.title="globalcorp-retail" \
      org.opencontainers.image.description="Globalcorp Retail API (catalog and orders)"
WORKDIR /app
COPY --from=build /src/build/install/globalcorp-retail/lib /app/lib
ENV STORAGE_MODE=memory PORT=8080
# Numeric UID so Kubernetes runAsNonRoot can verify it.
RUN addgroup -g 10001 app && adduser -u 10001 -G app -H -D -s /sbin/nologin app
USER 10001:10001
EXPOSE 8080
# Sized for a 256Mi container limit. -XX:-UsePerfData avoids writing to /tmp/hsperfdata.
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=60", "-Xss512k", "-XX:ReservedCodeCacheSize=32m", \
            "-XX:-UsePerfData", "-cp", "/app/lib/*", "com.globalcorp.retail.ApplicationKt"]
