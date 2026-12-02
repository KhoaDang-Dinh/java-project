FROM amazoncorretto:21-al2023-headless
WORKDIR /app
COPY --chown=10001:10001 target/container/app.jar ./app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
