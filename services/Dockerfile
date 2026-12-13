# syntax=docker/dockerfile:1.7
# Imagen común a los 6 servicios: docker build --build-arg SERVICIO=ms-usuarios services/
FROM maven:3.9.16-eclipse-temurin-25 AS build
ARG SERVICIO
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -q -pl "${SERVICIO}" -am package -DskipTests \
 && cp "${SERVICIO}/target/app.jar" /app.jar

FROM eclipse-temurin:25.0.5.1_2-jre-alpine
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app.jar /app/app.jar
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError" \
    TZ=America/Santiago
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
