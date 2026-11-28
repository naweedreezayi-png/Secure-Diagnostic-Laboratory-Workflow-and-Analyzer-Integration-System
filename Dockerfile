# syntax=docker/dockerfile:1

# ---- Build stage --------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Cache dependency resolution separately from source changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q clean package -DskipTests

# ---- Runtime stage --------------------------------------------------------
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

# Run as a non-root user (SRS 5.3 / OWASP hardening: never run as root).
RUN groupadd -r labapp && useradd -r -g labapp labapp
COPY --from=build /build/target/lab-workflow-system-*.jar app.jar
RUN chown labapp:labapp app.jar
USER labapp

EXPOSE 8080 6565
ENV SPRING_PROFILES_ACTIVE=docker

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
