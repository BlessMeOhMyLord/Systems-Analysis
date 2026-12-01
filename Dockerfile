# syntax=docker/dockerfile:1
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY common/ common/
COPY order-service/ order-service/
COPY notification-service/ notification-service/
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-jammy
ARG SERVICE
WORKDIR /app
COPY --from=build /build/${SERVICE}/target/app.jar app.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
