package com.example.taskgateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.io.BufferedReader;
import java.io.InputStreamReader;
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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

class TaskGatewayTests {

    private static DisposableServer backend;
    private static ConfigurableApplicationContext gateway;
    private static String address;

    @BeforeAll
    static void startServers() {
        backend = HttpServer.create().host("127.0.0.1").port(0).route(routes -> routes
                .post("/api/tasks", (request, response) -> response.status(201)
                        .header("Content-Type", "application/json")
                        .sendString(request.receive().asString()))
                .get("/events/tasks", (request, response) -> response
                        .header("Content-Type", "text/event-stream")
                        .send(Flux.concat(Mono.fromSupplier(() -> Unpooled.copiedBuffer(
                                "event:ready\ndata:ok\n\n", StandardCharsets.UTF_8)),
                                Mono.never()), value -> true))
                .get("/ws", (request, response) -> {
                    String origin = request.requestHeaders().get("Origin");
                    String host = request.requestHeaders().get("Host");
                    if (!("http://" + host).equals(origin)) {
                        return response.status(403).send();
                    }
                    return response.sendWebsocket((in, out) ->
                            out.sendString(in.receive().asString().map(text -> "Echo: " + text)));
                })).bindNow();

        gateway = SpringApplication.run(TaskGatewayApplication.class,
                "--server.port=0",
                "--TASK_API_HTTP_URI=http://127.0.0.1:" + backend.port(),
                "--TASK_API_WS_URI=ws://127.0.0.1:" + backend.port());
        address = "127.0.0.1:" + ((WebServerApplicationContext) gateway).getWebServer().getPort();
    }

    @AfterAll
    static void stopServers() {
        if (gateway != null) {
            gateway.close();
        }
        if (backend != null) {
            backend.disposeNow();
        }
    }

    @Test
    void forwardsRestRequestAndResponse() throws Exception {
        String json = "{\"title\":\"Learn Gateway\"}";
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request("/api/tasks")
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(201, response.statusCode());
            assertEquals(json, response.body());
        }
    }

    @Test
    void forwardsSseBeforeTheStreamCloses() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request("/events/tasks").GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (var reader = new BufferedReader(new InputStreamReader(response.body()))) {
                assertEquals(200, response.statusCode());
                assertTrue(response.headers().firstValue("Content-Type").orElseThrow()
                        .startsWith("text/event-stream"));
                var firstLine = CompletableFuture.supplyAsync(() -> {
                    try {
                        return reader.readLine();
                    } catch (java.io.IOException error) {
                        throw new java.io.UncheckedIOException(error);
                    }
                });
                assertEquals("event:ready", firstLine.get(5, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void forwardsWebSocketWithTheBrowserOrigin() throws Exception {
        var echo = new CompletableFuture<String>();
        try (var client = HttpClient.newHttpClient()) {
            var socket = client.newWebSocketBuilder().header("Origin", "http://" + address)
                    .buildAsync(URI.create("ws://" + address + "/ws"), new WebSocket.Listener() {
                        private final StringBuilder message = new StringBuilder();

                        @Override
                        public CompletionStage<?> onText(WebSocket socket, CharSequence data,
                                                         boolean last) {
                            message.append(data);
                            if (last) {
                                echo.complete(message.toString());
                            }
                            socket.request(1);
                            return null;
                        }
                    }).get(5, TimeUnit.SECONDS);
            try {
                socket.sendText("hello", true).get(5, TimeUnit.SECONDS);
                assertEquals("Echo: hello", echo.get(5, TimeUnit.SECONDS));
            } finally {
                socket.abort();
            }
        }
    }

    private static HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://" + address + path))
                .timeout(Duration.ofSeconds(5));
    }
}
