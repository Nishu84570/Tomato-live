# =========================================================
# STAGE 1 — BUILD REACT FRONTEND
# =========================================================

FROM node:24-bookworm-slim AS frontend-build

WORKDIR /frontend

COPY frontend/package.json frontend/package-lock.json ./

RUN --mount=type=cache,target=/root/.npm \
    npm ci \
    --no-audit \
    --no-fund \
    --prefer-offline \
    --fetch-retries=5 \
    --fetch-retry-mintimeout=10000 \
    --fetch-retry-maxtimeout=60000 \
    --fetch-timeout=300000

COPY frontend/ ./

ENV VITE_API_BASE_URL=/api

ARG VITE_REAL_WORLD_ENABLED=false
ENV VITE_REAL_WORLD_ENABLED=${VITE_REAL_WORLD_ENABLED}

RUN npm run build


# =========================================================
# STAGE 2 — BUILD SPRING BOOT BACKEND
# =========================================================

FROM maven:3.9-eclipse-temurin-21 AS backend-build

WORKDIR /build

COPY pom.xml maven-render-settings.xml ./

COPY src/ ./src/

COPY --from=frontend-build /frontend/dist/ \
    ./src/main/resources/static/

RUN --mount=type=cache,target=/root/.m2/repository \
    mvn \
    --settings /build/maven-render-settings.xml \
    -B \
    -ntp \
    -Dmaven.test.skip=true \
    package


# =========================================================
# STAGE 3 — PRODUCTION RUNTIME
# =========================================================

FROM eclipse-temurin:21-jre

WORKDIR /app

RUN useradd --system --uid 10001 --no-create-home tomato

COPY --from=backend-build \
    /build/target/Tomato_live-0.0.1-SNAPSHOT.jar \
    /app/app.jar

ENV JAVA_TOOL_OPTIONS="-Xms64m -Xmx220m \
-XX:MaxMetaspaceSize=160m \
-XX:ReservedCodeCacheSize=48m \
-XX:MaxDirectMemorySize=32m \
-XX:ActiveProcessorCount=2 \
-XX:+UseSerialGC \
-Xss512k"

ENV SPRING_PROFILES_ACTIVE=multi-restaurant

ENV PORT=8080

EXPOSE 8080

USER 10001

ENTRYPOINT ["java", "-jar", "/app/app.jar"]