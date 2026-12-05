# syntax=docker/dockerfile:1
# ---------- shared builder: compiles every module once ----------
FROM eclipse-temurin:17-jdk-noble AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle gradle.properties ./
COPY gradle gradle
COPY api api
COPY util util
COPY microservices microservices
COPY spring-cloud spring-cloud
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew bootJar -x test --no-daemon

# ---------- shared runtime base ----------
FROM eclipse-temurin:17-jre-noble AS runtime-base
ENV TZ=America/Fortaleza \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Duser.timezone=America/Fortaleza"
WORKDIR /app

FROM runtime-base AS eureka-server
COPY --from=build /workspace/spring-cloud/eureka-server/build/libs/app.jar app.jar
EXPOSE 8761
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime-base AS gateway
COPY --from=build /workspace/spring-cloud/gateway/build/libs/app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime-base AS usuario-service
COPY --from=build /workspace/microservices/usuario-service/build/libs/app.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime-base AS notificacao-service
COPY --from=build /workspace/microservices/notificacao-service/build/libs/app.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime-base AS contestacao-service
COPY --from=build /workspace/microservices/contestacao-service/build/libs/app.jar app.jar
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "app.jar"]
