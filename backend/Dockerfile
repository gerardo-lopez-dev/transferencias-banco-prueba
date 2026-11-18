# Build:  docker build --build-context api=../api -t banking-backend backend   (from app/)
# The jar bundles api/openapi.yaml (Swagger UI and contract tests), which lives outside backend/,
# so it comes in as the named build context "api".

# --- build stage: JDK, Maven wrapper, dependencies cached in their own layer ---
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build/backend
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY --from=api openapi.yaml /build/api/openapi.yaml
RUN ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q -DskipTests package && mv target/banking-*.jar /build/app.jar

# --- runtime stage: JRE only, non-root, no secrets (everything comes from environment variables) ---
FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /build/app.jar app.jar
USER app
# 8080: API · 8081: management (health, info, prometheus)
EXPOSE 8080 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
