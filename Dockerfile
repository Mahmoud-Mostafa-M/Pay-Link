# =============================================================================
# PayLink - Multi-stage Docker build (Java 21 + Spring Boot 4.2.0)
# =============================================================================
FROM eclipse-temurin:21-jdk-alpine AS build

WORKDIR /workspace

# Copy Maven wrapper and pom.xml first for dependency layer caching
COPY .mvn/ .mvn/
COPY mvnw pom.xml checkstyle.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

# Copy application source and package the executable Spring Boot JAR
COPY src/ src/
RUN ./mvnw -B package -DskipTests

# =============================================================================
# Runtime stage (minimal JRE + non-root user)
# =============================================================================
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# Install curl for container health checks and create a non-root system user
RUN apk add --no-cache curl \
    && addgroup -S paylink \
    && adduser -S paylink -G paylink

COPY --from=build /workspace/target/*.jar /app/app.jar
RUN chown -R paylink:paylink /app

USER paylink

EXPOSE 8000

HEALTHCHECK --interval=10s --timeout=3s --start-period=20s --retries=5 \
    CMD curl --fail --silent http://localhost:8000/api/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
