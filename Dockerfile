FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN apk add --no-cache curl \
    && addgroup -S shortlist \
    && adduser -S shortlist -G shortlist \
    && mkdir -p /app/uploads \
    && chown -R shortlist:shortlist /app

COPY --from=build --chown=shortlist:shortlist /app/target/*.jar app.jar

USER shortlist
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
