# Multi-stage Docker build for VAANI Spring Boot backend
# Stage 1: Build the JAR with Maven & Java 21
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /workspace

COPY settings.xml /root/.m2/settings.xml
COPY pom.xml .
RUN mvn -B -q dependency:go-offline -Dmaven.wagon.http.retryHandler.count=5 || true

COPY src ./src
RUN mvn -B clean package -DskipTests -Dmaven.wagon.http.retryHandler.count=5

# Stage 2: Minimal runtime image with JRE 21
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=builder /workspace/target/*.jar app.jar

ENV JAVA_TOOL_OPTIONS="-Xmx300m"
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
