# syntax=docker/dockerfile:1

# --- Build stage: compile and package the Spring Boot fat jar ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# Copy the pom first so the dependency layer is cached until pom.xml changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# --- Runtime stage: only a JRE + the jar ---
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/death-tracker.jar app.jar
# Where the H2 database file goes (mounted as a volume by docker-compose.yml).
RUN mkdir -p /data
ENV DATA_DIR=/data
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
