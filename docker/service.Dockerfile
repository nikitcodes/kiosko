# syntax=docker/dockerfile:1
# =====================================================================================
# DOCKERFILE ÚNICO PARA TODOS LOS SERVICIOS (multi-stage build)
# =====================================================================================
# Se usa así (lo hace docker compose):  docker build --build-arg MODULE=auth-service -f docker/service.Dockerfile .
#
# Etapa 1 "build": imagen con Maven + JDK. Compila SOLO el módulo pedido y lo que necesita (-am).
# Etapa 2 final  : imagen con solo el JRE (más pequeña, sin compilador ni código fuente).
# El resultado final no contiene Maven, ni tu código, ni la caché .m2: menos superficie de ataque.
# =====================================================================================
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /workspace
# Copiamos primero los pom.xml... (en un proyecto grande se haría "mvn dependency:go-offline" aquí
# para aprovechar la caché de capas de Docker)
COPY pom.xml .
COPY libs libs
COPY services services
# --mount=type=cache: reutiliza las dependencias descargadas entre builds (BuildKit)
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl services/${MODULE} -am package -DskipTests

FROM eclipse-temurin:21-jre
ARG MODULE
# Usuario sin privilegios: si alguien compromete la app, no es root dentro del contenedor.
RUN groupadd --system app && useradd --system --gid app --home /app app \
    && mkdir -p /data/keys && chown -R app:app /data
WORKDIR /app
COPY --from=build /workspace/services/${MODULE}/target/${MODULE}-*.jar /app/app.jar
USER app
# MaxRAMPercentage: la JVM usa como máximo el 75% de la memoria que Docker le asigna al contenedor
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
