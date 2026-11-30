# Build stage: compile the jar with Maven. Dependencies are a separate layer so code changes don't re-download them.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# Run stage: JRE only, non-root user.
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8083
# The JVM's default heap in a container is 25% of its memory (256 MB of the 1 GB task), too little for decoding
# uploaded photos. 75% leaves the rest for metaspace, threads and native memory.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
