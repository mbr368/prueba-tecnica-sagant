# Stage 1: Build Stage
FROM maven:3.9.6-eclipse-temurin-21-alpine AS builder

WORKDIR /app

# Copy pom.xml and download dependencies to leverage Docker cache
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy source code and build package
COPY src ./src
RUN mvn package -DskipTests -B

# Stage 2: Runtime Stage
FROM eclipse-temurin:21-jre-alpine AS runner

WORKDIR /app

# Create a secure non-root group and user
# Alpine has 'nobody' by default, but let's configure a dedicated non-root user for optimal production isolation
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Copy the compiled JAR from builder stage
COPY --from=builder /app/target/notification-hub-0.0.1-SNAPSHOT.jar app.jar

# Ensure correct permissions
RUN chown -R appuser:appgroup /app

# Switch to non-root user
USER appuser

# Expose default Spring Boot port
EXPOSE 8080

# Environment variables with sensible defaults
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_OPTS="-XX:+UseG1GC -XX:+UseStringDeduplication"

# Run application using exec format
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
