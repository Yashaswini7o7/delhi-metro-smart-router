# ---- build stage: compile with Maven ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# settings.xml points Maven at Google's mirror of Maven Central (avoids rate limits on shared build servers)
COPY settings.xml pom.xml ./
RUN mvn -q -B -s settings.xml dependency:go-offline
COPY src ./src
RUN mvn -q -B -s settings.xml package -DskipTests

# ---- runtime stage: small JRE image with just the jar ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/metro-router-*.jar app.jar
EXPOSE 8080
# cap heap so it fits small free-tier instances (512 MB)
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+UseSerialGC", "-jar", "app.jar"]