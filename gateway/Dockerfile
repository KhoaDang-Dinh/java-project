FROM amazoncorretto:21-al2023-headless
WORKDIR /app
COPY --chown=10001:10001 target/taskgateway.jar ./app.jar
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
