# Build from the repository root: the private admin app belongs in this image, never in the public S3 build.
FROM node:24-alpine AS admin-ui
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
COPY config/admin-api.properties /config/admin-api.properties
ARG APP_PUBLIC_URL=http://localhost:3000
ENV APP_PUBLIC_URL=$APP_PUBLIC_URL
RUN npm run build

# Build stage: compile the jar with Maven. Dependencies are a separate layer so code changes don't re-download them.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY gateway/pom.xml .
RUN mvn -q -B dependency:go-offline
COPY gateway/src ./src
COPY config/admin-api.properties /config/admin-api.properties
COPY --from=admin-ui /frontend/dist-admin/ ./src/main/resources/admin-ui/
RUN mvn -q -B package -DskipTests

# Run stage: JRE only, non-root user.
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
