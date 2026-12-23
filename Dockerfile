# Tests are not run here: they need Docker themselves. See "Tests" in AGENTS.md.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -Dmaven.test.skip=true

FROM eclipse-temurin:21-jre
RUN useradd --system app
USER app
WORKDIR /app
COPY --from=build /build/target/bike-monitor-*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
