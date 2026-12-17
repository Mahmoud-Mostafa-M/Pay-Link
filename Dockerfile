# =============================================================================
# PayLink - Build Stage (Java 25 + Maven Wrapper)
# =============================================================================
FROM eclipse-temurin:25-jdk-alpine AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src/ src/
RUN ./mvnw -B package -DskipTests

# =============================================================================
# PayLink - Runtime Stage (Java 25 JRE + non-root user)
# =============================================================================
FROM eclipse-temurin:25-jre-alpine

WORKDIR /app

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
