FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/factory-planner.jar app.jar
# The volume with downloaded servers of the game takes its owner from here.
RUN mkdir /factorio && chown 10001 /factorio
ENV FACTORIO_DIRECTORY=/factorio
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
