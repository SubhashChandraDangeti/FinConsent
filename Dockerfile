FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY backend backend
COPY mock-bank mock-bank
ARG MODULE=backend
RUN mvn -B -pl ${MODULE} -am package -DskipTests
RUN cp ${MODULE}/target/${MODULE}-1.0.0.jar /app/service.jar
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /app/service.jar app.jar
USER app
ENTRYPOINT ["java","-jar","app.jar"]
