# ==================================================
# Stage 1 - Build
# ==================================================

FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /app

COPY . .

RUN mvn -B -pl driver-service -am clean package -DskipTests

# ==================================================
# Stage 2 - Runtime
# ==================================================

FROM eclipse-temurin:17-jre

WORKDIR /app

RUN groupadd --system cabride \
    && useradd --system --gid cabride cabride

COPY --from=builder /app/driver-service/target/driver-service-0.0.1-SNAPSHOT.jar app.jar

USER cabride

EXPOSE 8083

ENTRYPOINT ["java", "-jar", "app.jar"]