# Spring Boot Task API with Spring Cloud Gateway

A Java 21 and Spring Boot 4.0.10 project for the EC2 lab. Maven builds the Task API and gateway, Jenkins runs JUnit and builds both images, and Docker Compose runs them with MySQL, Redis, and Kafka.

## Build and test on EC2

```bash
bash mvnw -B clean verify
bash mvnw -B -f gateway/pom.xml clean verify
```

The Maven Wrapper downloads Maven on first use. JUnit starts Spring Boot on a random loopback port, uses H2 for persistence, starts an embedded Kafka broker, and disables caching. It tests greetings, task creation and reads, invalid input, missing tasks, delivery from a committed task write through Kafka to SSE, and WebSocket echo. The gateway tests run the real Spring Cloud Gateway against a local test backend and verify REST, SSE, and WebSocket forwarding. Maven writes the JARs and test reports under `target/` and `gateway/target/`.

## Run with Docker on EC2

You need Docker Engine and the Compose v2 plugin. Copy the example environment file and edit the two passwords before launching. The `.gitignore` excludes the local copy.

```bash
umask 077
cp .env.example .env
vi .env
mkdir -p target/container
cp target/taskapi-0.0.1-SNAPSHOT.jar target/container/app.jar
docker build -t taskapi:local .
docker build -t taskgateway:local gateway
docker compose up --detach --wait --wait-timeout 180
```

From the EC2 shell, check that the gateway forwards requests to the app:

```bash
curl -fsS 'http://127.0.0.1:8081/hello?name=Khoa'
curl -i http://127.0.0.1:8081/api/tasks
```

## How Spring Cloud fits

`gateway/` is a separate Spring Boot application using Spring Cloud Gateway Server WebFlux. It has its own Maven project and Dockerfile. `gateway/src/main/resources/application.yml` forwards `/hello`, `/api/tasks`, and `/events/tasks` to the Task API over HTTP, and `/ws` via WebSocket. The WebSocket route preserves the original Host header so the backend can check the browser origin. The gateway runs on port 8081 and reaches the Task API at `app:8080` on the Compose network. Vue can use a single origin for all four routes when served behind the same frontend proxy.

Spring Cloud 2025.1.5 is managed by the gateway's Maven BOM and paired with Spring Boot 4.0.10. The original backend still runs the task API and Kafka consumer.

To add the gateway by hand, start with `gateway/pom.xml` and import the Spring Cloud BOM. Add the Gateway Server WebFlux starter, then create `TaskGatewayApplication.java` with the standard Spring Boot `main` method. Define the HTTP and WebSocket routes in `gateway/src/main/resources/application.yml`. In Compose, publish port 8081 on the gateway and set its destination to the existing `app` service. Finish by running both Maven builds and adding the gateway image to the Jenkins deployment.

## Try the API

| Route | Behavior |
|---|---|
| `GET /hello?name=Khoa` | Returns a greeting. Set `APP_GREETING` to change the prefix. |
| `POST /api/tasks` | Creates a task in MySQL and returns `201` with a `Location` header. |
| `GET /api/tasks` | Lists tasks from MySQL. |
| `GET /api/tasks/{id}` | Returns one task. Redis caches successful reads for 60 seconds. |
| `GET /events/tasks` | Streams `task-created` events consumed from Kafka after the database commits. |
| `/ws` | Echoes text frames over WebSocket. |

Open the SSE stream in one SSH session:

```bash
curl -N http://127.0.0.1:8081/events/tasks
```

Wait for `ready`, then create a task from another session:

```bash
curl -i -H 'Content-Type: application/json' \
  -d '{"title":"Run the Spring Boot lab"}' \
  http://127.0.0.1:8081/api/tasks
```

Use the returned ID to fetch the task twice. Check `docker compose logs app` for a MySQL SELECT on the first uncached read. For ID 1 you can inspect the cache with `docker compose exec redis redis-cli TTL 'taskById::1'`.

To test WebSocket from your laptop, forward port 8081 over SSH and open `http://127.0.0.1:8081/hello` in a browser. Run this in the page console:

```js
const socket = new WebSocket(`ws://${location.host}/ws`)
socket.onmessage = ({ data }) => console.log(data)
socket.onopen = () => socket.send('hello')
```

## Run Jenkins

1. Commit the project to Git, including `.mvn/`, the wrapper scripts, and `Jenkinsfile`.
2. Use a Jenkins agent labeled `ec2-linux` on the EC2 host that will run the app. The job needs Java 21, Git, curl, Docker Engine, and Compose v2. The agent user needs permission to use Docker. Use a dedicated lab agent and a trusted branch because Docker access can grant host-level privileges.
3. Install the Jenkins Pipeline, Git, JUnit, and Credentials Binding plugins. Add your filled-in Compose environment file as a **Secret file** with ID `taskapi-compose-env`.
4. Create a **Pipeline script from SCM** job and point it at your repo and `Jenkinsfile`. Click **Build Now**.

A successful job publishes JUnit results, archives both JARs, builds images tagged with the commit and build number, and deploys them on EC2. The final smoke test calls the MySQL-backed list endpoint through the gateway. Compose checks that MySQL, Redis, and Kafka are ready.

## Add Kafka step by step

1. **`pom.xml`.** Add `spring-boot-starter-kafka` for the producer and consumer APIs and `spring-kafka-test` for the embedded test broker.
2. **`compose.yaml` and `application.properties`.** Start one Kafka broker in KRaft mode. The application reaches it at `kafka:9092` inside Compose. The broker stays on the Compose network.
3. **`realtime/TaskKafkaConfig.java`.** Define the `task-created` topic with one partition and one replica for this lab.
4. **`realtime/TaskKafkaPublisher.java`.** The task service already raises a Spring `TaskCreated` event. The producer handles it after the database commits, serializes the task as JSON, and sends it with the task ID as the Kafka key.
5. **`realtime/TaskKafkaConsumer.java`.** The listener reads the Kafka record, deserializes the payload, and calls `TaskEventsController.broadcastTaskCreated()`. This replaces the original direct connection between the database event and the SSE controller.
6. **`TaskApiTests.java`.** Run the test with an embedded broker. The existing test opens the SSE stream, writes a task through REST, and verifies it receives the notification after it passes through Kafka.

After starting Docker Compose and creating a task, inspect the topic from the EC2 shell:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server kafka:9092 --topic task-created \
  --from-beginning --property print.key=true --timeout-ms 10000
```

You should see the task ID and JSON. The command exits after the idle timeout.

## Lab deployment details

- Only the gateway port is published, bound to EC2 loopback. To use it from your laptop, run `ssh -i YOUR_KEY.pem -N -L 8081:127.0.0.1:8081 ec2-user@YOUR_EC2_HOST`.
- MySQL uses the persistent `taskapi_mysql-data` volume. Docker Compose preserves the volume when recreating the app. Keep MySQL credentials consistent with the initialized volume. For a manually launched stack, use the same credentials as Jenkins when switching to CI deployment.
- The single app container can briefly go offline during replacement. A failed deployment leaves the stack available for diagnosis.
- Kafka records persist in the `taskapi_kafka-data` volume. The SSE endpoint sends live notifications to subscribers on this app instance.
- The database commit and the Kafka send are separate operations. If the app stops or Kafka delivery fails after the commit, the task stays saved and the notification can be lost. This lab logs send failures. A transactional outbox would provide recoverable publishing.
- The consumer group delivers each record to one app replica. This setup assumes one app replica with local SSE subscribers.
