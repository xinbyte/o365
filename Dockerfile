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
COPY src ./src
COPY pom.xml ./
COPY --from=web /web/dist ./src/main/resources/static/app
RUN mvn -f ./pom.xml clean package

#
# Runtime
#
FROM eclipse-temurin:11-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends openssl curl \
    && rm -rf /var/lib/apt/lists/*

COPY --from=build ./target/*.jar /usr/local/lib/1.jar
COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod +x /usr/local/bin/docker-entrypoint.sh

EXPOSE 9527 8443

HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD sh -c 'curl -fsS http://127.0.0.1:9527/ >/dev/null || curl -kfsS https://127.0.0.1:8443/ >/dev/null'

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
