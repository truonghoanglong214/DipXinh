# Stage 1: Build Spring Boot executable jar
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# Stage 2: Minimal JRE runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN apk add --no-cache curl \
    && addgroup -S dipxinh \
    && adduser -S -G dipxinh dipxinh \
    && mkdir -p /app/uploads \
    && chown -R dipxinh:dipxinh /app

COPY --from=builder /build/target/backend-*.jar /app/app.jar

USER dipxinh
EXPOSE 8080

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"
ENV MEDIA_UPLOAD_DIR=/app/uploads

HEALTHCHECK --interval=15s --timeout=5s --retries=5 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
