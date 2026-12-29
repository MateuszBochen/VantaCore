# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src src
RUN mvn -B -DskipTests package

# ---- runtime ----
FROM eclipse-temurin:21-jre-jammy
RUN useradd --system --create-home --home-dir /app mirror

WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
RUN mkdir -p /var/lib/azure-devops-mirror && chown mirror /var/lib/azure-devops-mirror
VOLUME /var/lib/azure-devops-mirror

USER mirror
ENTRYPOINT ["java", "-jar", "app.jar"]
