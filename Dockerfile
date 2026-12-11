FROM eclipse-temurin:25-jdk AS backend-build

WORKDIR /app

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN sed -i 's/\r$//' mvnw .mvn/wrapper/maven-wrapper.properties && chmod +x mvnw

RUN ./mvnw dependency:go-offline -B

COPY src/ src/

RUN ./mvnw package -DskipTests -B

FROM eclipse-temurin:25-jre AS runtime-base

WORKDIR /app

RUN rm -rf /var/lib/apt/lists/* && \
    apt-get clean && \
    apt-get update -o Acquire::CompressionTypes::Order::=gz && \
    apt-get install -y --no-install-recommends ca-certificates curl && \
    update-ca-certificates && \
    rm -rf /var/lib/apt/lists/*

RUN addgroup --system appgroup && adduser --system --ingroup appgroup appuser

ENV PORT=8080

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD curl -fsS http://localhost:${PORT}/actuator/health || exit 1

ENTRYPOINT ["java", \
  "-Djavax.net.ssl.trustStore=/opt/java/openjdk/lib/security/cacerts", \
  "-Djavax.net.ssl.trustStorePassword=changeit", \
  "-Djdk.tls.client.protocols=TLSv1.2,TLSv1.3", \
  "-jar", "app.jar"]

FROM runtime-base AS prebuilt

COPY --chown=appuser:appgroup docker-jar/app.jar app.jar
USER appuser

FROM runtime-base AS runtime

COPY --from=backend-build --chown=appuser:appgroup /app/target/*.jar app.jar
USER appuser
