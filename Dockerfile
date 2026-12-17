# syntax=docker/dockerfile:1
ARG JAVA_VERSION=21

FROM eclipse-temurin:${JAVA_VERSION}-jdk-alpine AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# strip Windows line endings so mvnw runs after a Windows checkout
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
COPY checkstyle.xml ./
COPY src/ src/
# tests run in CI, not during the image build
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B clean package -DskipTests

FROM eclipse-temurin:${JAVA_VERSION}-jre-alpine
WORKDIR /app
RUN addgroup -S paylink && adduser -S paylink -G paylink
COPY --from=build /workspace/target/*.jar app.jar
USER paylink
ENV SERVER_PORT=8000
EXPOSE 8000
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
