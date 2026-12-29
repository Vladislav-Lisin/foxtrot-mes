FROM maven:3.9.9-eclipse-temurin-17 AS builder
WORKDIR /app

COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .
COPY mvnw.cmd .
COPY src src

RUN mvn -DskipTests clean package

FROM eclipse-temurin:17-jre
WORKDIR /app

# ffmpeg нужен для сжатия больших видео в чатах (FileStorageService.compressVideo)
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg \
    && rm -rf /var/lib/apt/lists/*

COPY --from=builder /app/target/messenger-0.0.1-SNAPSHOT.jar app.jar

USER 1000:1000
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
