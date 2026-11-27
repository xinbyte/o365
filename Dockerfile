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
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
# Keep the dependency layer stable so source-only changes do not re-download
# the whole Maven repository on every image build.
COPY pom.xml ./
RUN mvn -B -DskipTests dependency:go-offline
COPY src ./src
COPY --from=web /web/dist ./src/main/resources/static/app
RUN mvn -B package

#
# Runtime-only image. Build tools stay in the builder stages.
#
FROM eclipse-temurin:17-jre-alpine

ARG VERSION=2.0.0
LABEL org.opencontainers.image.title="O365 Admin" \
      org.opencontainers.image.description="Self-hosted Microsoft 365 administration panel" \
      org.opencontainers.image.version="$VERSION" \
      org.opencontainers.image.licenses="MIT"

RUN apk add --no-cache ca-certificates openssl curl su-exec tzdata \
    && addgroup -S -g 10001 o365 \
    && adduser -S -D -H -u 10001 -G o365 o365 \
    && mkdir -p /app /data \
    && chown -R o365:o365 /app /data

WORKDIR /app
VOLUME ["/data"]

ENV TZ=UTC \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    HOME=/tmp \
    DB_URL="jdbc:h2:/data/o365;DB_CLOSE_DELAY=-1"

COPY --from=build --chown=o365:o365 /build/target/*.jar /app/app.jar
COPY --chown=o365:o365 LICENSE THIRD_PARTY_NOTICES.md /app/
COPY --chown=root:root docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod 755 /usr/local/bin/docker-entrypoint.sh

EXPOSE 9527 8443
STOPSIGNAL SIGTERM

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD sh -c 'if [ "${TLS_ENABLED:-false}" = "true" ]; then curl -kfsS "https://127.0.0.1:${TLS_PORT:-8443}/app/" >/dev/null; else curl -fsS "http://127.0.0.1:${SERVER_PORT:-9527}/app/" >/dev/null; fi'

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
