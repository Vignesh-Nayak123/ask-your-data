package com.askdata.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.askdata.generator.English2SqlGenerator;
import com.sun.net.httpserver.HttpServer;

/**
 * Uses the real HTTP client from GeneratorConfig against a real local HTTP server
 * (no mocks), to check what actually goes over the wire.
 *
 * Regression test: Java's client used to send "Upgrade: h2c", which uvicorn rejects
 * by dropping the request body, so the model server answered 422 "body missing".
 */
class GeneratorHttpClientTest {

    private HttpServer server;
    private final AtomicReference<String> upgradeHeader = new AtomicReference<>();
    private final AtomicReference<String> protocol = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/generate", exchange -> {
            upgradeHeader.set(exchange.getRequestHeaders().getFirst("Upgrade"));
            protocol.set(exchange.getProtocol());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"sql\": \"SELECT count(*) FROM customers\", \"error\": null}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsPlainHttp11WithTheJsonBody() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        RestClient client = GeneratorConfig.restClient(RestClient.builder(), baseUrl, 10);

        String sql = new English2SqlGenerator(client).generate("How many customers?", "DDL");

        assertThat(sql).isEqualTo("SELECT count(*) FROM customers");
        assertThat(upgradeHeader.get()).as("Upgrade header").isNull();
        assertThat(protocol.get()).isEqualTo("HTTP/1.1");
        assertThat(body.get())
                .contains("\"question\":\"How many customers?\"")
                .contains("\"schema_text\":\"DDL\"")
                .contains("\"self_correct\":false");
    }
}
