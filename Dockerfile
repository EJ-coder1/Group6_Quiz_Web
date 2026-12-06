FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY src src
COPY build.sh .
RUN sh build.sh

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir -p /app/data && chown -R 10001:10001 /app
COPY --from=build /build/Group6_Quiz_Web.jar /app/app.jar
ENV HOST=0.0.0.0 PORT=8080 DATA_DIR=/app/data
USER 10001
EXPOSE 8080
CMD ["java","-jar","/app/app.jar"]
