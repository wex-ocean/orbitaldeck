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

USER orbital
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
