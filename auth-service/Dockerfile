# Build stage: compile the jar with Maven. Dependencies are a separate layer so code changes don't re-download them.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY auth-service/pom.xml .
RUN mvn -q -B dependency:go-offline
COPY auth-service/src ./src
COPY config/admin-api.properties /config/admin-api.properties
RUN mvn -q -B package -DskipTests

# Run stage: JRE only, non-root user.
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
