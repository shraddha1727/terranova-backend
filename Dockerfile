# --- Build stage: compile the Spring Boot jar (tests run locally with ./mvnw test) ---
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# --- Run stage: slim JRE image ---
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/terranova-backend-0.0.1-SNAPSHOT.jar app.jar
# Render sets PORT; application.properties already binds server.port=${PORT:8080}
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC"
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
