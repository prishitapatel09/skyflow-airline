# The recipe for the backend image (Phase 9). Two stages: build with big tools, ship only the result.

# --- Stage 1: build. Has the full JDK and Maven; thrown away afterwards. ---
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src/backend
# The gRPC contract, shared with the email service. It lives outside this folder, so
# docker-compose.yml passes it in as a second build folder called "proto".
COPY --from=proto . /src/proto/
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
# The cache mount keeps downloaded libraries between builds, without putting them in the image.
# Tests are skipped here: they need Docker themselves (Testcontainers), so they run before this step.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests

# --- Stage 2: run. Only a Java runtime and our .jar. ---
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
# Don't run as root: if someone breaks into the app, they get a user with no powers
RUN adduser -S -D -H skyflow
COPY --from=build /src/backend/target/skyflow-api-*.jar app.jar
USER skyflow
# 8080: the website's API. 9090: gRPC, only for our own services
EXPOSE 8080 9090
# Java may use up to 75% of the memory the container is given
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
