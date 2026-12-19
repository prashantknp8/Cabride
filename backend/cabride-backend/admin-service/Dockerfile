# ==================================================
# Stage 1 - Build
# ==================================================

FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /app

COPY . .

RUN mvn -B -pl admin-service -am clean package -DskipTests

# ==================================================
# Stage 2 - Runtime
# ==================================================

FROM eclipse-temurin:17-jre

WORKDIR /app

RUN groupadd --system cabride \
    && useradd --system --gid cabride cabride

COPY --from=builder /app/admin-service/target/admin-service-1.0.0.jar app.jar

USER cabride

EXPOSE 8085

ENTRYPOINT ["java", "-jar", "app.jar"]