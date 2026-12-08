FROM maven:3.9.9-eclipse-temurin-17-alpine AS build
WORKDIR /workspace
COPY pom.xml .
COPY common/pom.xml common/
COPY policy-service/pom.xml policy-service/
COPY claims-service/pom.xml claims-service/
COPY notification-service/pom.xml notification-service/
COPY common/src common/src
RUN mvn -B -pl common install -DskipTests && mvn -B -pl claims-service dependency:go-offline
COPY claims-service/src claims-service/src
RUN mvn -B -pl claims-service package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app && apk add --no-cache wget
COPY --from=build /workspace/claims-service/target/*.jar app.jar
USER app
EXPOSE 8082
HEALTHCHECK --interval=15s --timeout=5s --retries=5 CMD wget -qO- http://localhost:8082/actuator/health >/dev/null || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
