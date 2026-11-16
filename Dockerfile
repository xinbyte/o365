#
# Frontend build
#
FROM node:22-bookworm-slim AS web
WORKDIR /web
ARG VITE_USE_MOCK=false
ARG VITE_API_BASE=/api/v1
ENV VITE_USE_MOCK=$VITE_USE_MOCK
ENV VITE_API_BASE=$VITE_API_BASE
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

#
# Backend build, with the React build copied into Spring Boot static resources.
#
FROM maven:3.6.0-jdk-11-slim AS build
WORKDIR /build
# Keep the dependency layer stable so source-only changes do not re-download
# the whole Maven repository on every image build.
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
COPY --from=web /web/dist ./src/main/resources/static/app
RUN mvn -B -DskipTests package

#
# Runtime
#
# Alpine keeps the runtime image small. The application runs as the unprivileged
# "o365" user; the entrypoint uses su-exec only to fix volume ownership and then
# drops privileges before starting Java.
FROM eclipse-temurin:11-jre-alpine

RUN apk add --no-cache ca-certificates openssl curl su-exec tzdata \
    && addgroup -S -g 10001 o365 \
    && adduser -S -D -H -u 10001 -G o365 o365 \
    && mkdir -p /app /data \
    && chown -R o365:o365 /app /data

ENV TZ=UTC \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    HOME=/tmp

COPY --from=build --chown=o365:o365 /build/target/*.jar /app/app.jar
COPY --chown=root:root docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod 755 /usr/local/bin/docker-entrypoint.sh

EXPOSE 9527 8443
STOPSIGNAL SIGTERM

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD sh -c 'curl -fsS http://127.0.0.1:9527/ >/dev/null || curl -kfsS https://127.0.0.1:8443/ >/dev/null'

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
