FROM maven:3.9-eclipse-temurin-25 AS builder
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S orbital && adduser -S orbital -G orbital
WORKDIR /app

COPY --from=builder /workspace/target/*.jar /app/app.jar
RUN chown orbital:orbital /app/app.jar

ENV JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 -Djava.security.egd=file:/dev/./urandom"

USER orbital
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=35s --retries=5 \
  CMD wget --no-verbose --tries=1 --spider http://127.0.0.1:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
