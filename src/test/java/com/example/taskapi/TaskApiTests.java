package com.example.taskapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EmbeddedKafka(partitions = 1, bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class TaskApiTests {

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @AfterEach
    void closeClient() {
        http.shutdownNow();
    }

    @Test
    void createsAndReadsATaskAndStreamsItsCreation() throws Exception {
        var stream = http.send(
                request("/events/tasks").header("Accept", "text/event-stream").GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());

        try (var reader = new BufferedReader(
                new InputStreamReader(stream.body(), StandardCharsets.UTF_8))) {
            assertThat(stream.statusCode()).isEqualTo(200);
            assertThat(readEvent(reader)).contains("event:ready");

            var created = postTask("""
                    {"title":"Practice SSE"}
                    """);
            assertThat(created.statusCode()).isEqualTo(201);
            assertThat(created.body()).contains("\"title\":\"Practice SSE\"");

            String taskPath = created.headers().firstValue("Location").orElseThrow();
            assertThat(get(taskPath).body()).isEqualTo(created.body());
            assertThat(get("/api/tasks").body()).contains(created.body());

            assertThat(readEvent(reader))
                    .contains("event:task-created", "\"title\":\"Practice SSE\"");
        }
    }

    @Test
    void handlesInvalidInputAndMissingTasks() throws Exception {
        assertThat(postTask("""
                {"title":"  "}
                """).statusCode()).isEqualTo(400);
        assertThat(get("/api/tasks/0").statusCode()).isEqualTo(404);
    }

    @Test
    void greetsTheRequestedPerson() throws Exception {
        var response = get("/hello?name=Khoa");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("Hey Khoa!");
    }

    @Test
    void echoesAWebSocketMessage() throws Exception {
        var echo = new CompletableFuture<String>();
        var socket = http.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws"),
                        new WebSocket.Listener() {
                            private final StringBuilder message = new StringBuilder();

                            @Override
                            public CompletionStage<?> onText(
                                    WebSocket socket, CharSequence data, boolean last) {
                                message.append(data);
                                if (last) {
                                    echo.complete(message.toString());
                                }
                                socket.request(1);
                                return null;
                            }

                            @Override
                            public void onError(WebSocket socket, Throwable error) {
                                echo.completeExceptionally(error);
                            }
                        }).get(5, TimeUnit.SECONDS);

        try {
            socket.sendText("hello", true).get(5, TimeUnit.SECONDS);
            assertThat(echo.get(5, TimeUnit.SECONDS)).isEqualTo("Echo: hello");
        } finally {
            socket.abort();
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postTask(String json) throws Exception {
        return http.send(
                request("/api/tasks").header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String readEvent(BufferedReader reader) throws Exception {
        return CompletableFuture.supplyAsync(() -> {
            var event = new StringBuilder();
            try {
                String line;
                while ((line = reader.readLine()) != null && !line.isEmpty()) {
                    event.append(line).append('\n');
                }
                return event.toString();
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        }).get(30, TimeUnit.SECONDS);
    }
}
