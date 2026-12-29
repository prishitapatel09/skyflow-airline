# The recipe for the backend image (Phase 9). Three stages: build with big tools, ship only the result.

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

# --- Stage 2: unpack the .jar (libraries next to it, not inside), which the startup cache needs ---
FROM eclipse-temurin:25-jre-alpine AS extract
COPY --from=build /src/backend/target/skyflow-api-*.jar /tmp/app.jar
RUN java -Djarmode=tools -jar /tmp/app.jar extract --destination /app

# --- Stage 3: run. Only a Java runtime and our program. ---
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
# Don't run as root: if someone breaks into the app, they get a user with no powers
RUN adduser -S -D -H skyflow
COPY --from=extract /app/ ./
# A practice start: Java remembers what it loaded and prepared in app.aot, and every later start
# reuses that, which roughly halves the starting time. That matters online, where a visitor
# waits while a sleeping server starts. There is no database while
# building, so everything that needs one is off.
RUN java -XX:+UseSerialGC -XX:AOTCacheOutput=app.aot -Xlog:aot*=error -Dspring.context.exit=onRefresh \
    -Dspring.flyway.enabled=false -Dskyflow.demo-flights.enabled=false \
    -Dspring.jpa.hibernate.ddl-auto=none -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -jar app.jar && test -s app.aot
USER skyflow
# 8080: the website's API. 9090: gRPC, only for our own services
EXPOSE 8080 9090
# Java may use up to 75% of the memory the container is given. The garbage collector must be the
# same one as in the practice start (Serial: made for small containers).
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:AOTCache=app.aot", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
