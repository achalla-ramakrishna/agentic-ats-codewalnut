# One image: builds the React app, bakes it into the Spring Boot jar, runs as non-root.
# Tests are not run here — CI runs them (backend on MySQL, frontend lint/test/build).

FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS api
WORKDIR /app
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
# ffmpeg makes MP4 copies of interview recordings for iPhones and Safari, which can't play Chrome's WebM.
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/*
RUN groupadd --system ats && useradd --system --gid ats ats \
    # AI interview videos (ATS_MEDIA_DIR defaults to /app/data/media); mount a volume here to keep them.
    && mkdir -p /app/data/media && chown -R ats:ats /app/data
COPY --from=api /app/target/ats-*.jar /app/app.jar
USER ats
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
