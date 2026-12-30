# syntax=docker/dockerfile:1

# ---- Build: needs the JDK and Maven, which the running app does not ----
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
# Downloads the libraries in their own layer, so a code change does not
# download them again.
RUN ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B package -DskipTests

# ---- Run: only Java and the jar ----
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/target/order-api.jar app.jar
USER app
EXPOSE 8080
# Free hosting plans have 512 MB; this keeps the heap inside it.
CMD ["java", "-XX:MaxRAMPercentage=60", "-XX:+UseSerialGC", "-jar", "app.jar"]
