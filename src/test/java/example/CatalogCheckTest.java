package example;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

final class CatalogCheckTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void discoversOnlyOneCallbackAndMakesOneExplicitRead() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = serve(calls, "string");
        try (var client = McpClient.sync(HttpClientStreamableHttpTransport
                .builder("http://127.0.0.1:" + server.getAddress().getPort()).endpoint("/mcp").build())
                .requestTimeout(Duration.ofSeconds(7)).build()) {
            client.initialize();
            CatalogCheck catalog = new CatalogCheck(client);
            assertEquals(0, calls.get());
            assertThrows(IllegalArgumentException.class, () -> catalog.lookupModel("invalid slug"));
            assertEquals(0, calls.get());
            var content = JSON.readTree(catalog.lookupModel("fixture-video"));
            assertEquals("fixture-video", JSON.readTree(content.get(0).path("text").asString()).path("slug").asString());
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsSchemaDriftWithoutInvokingTheTool() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = serve(calls, "integer");
        try (var client = McpClient.sync(HttpClientStreamableHttpTransport
                .builder("http://127.0.0.1:" + server.getAddress().getPort()).endpoint("/mcp").build())
                .requestTimeout(Duration.ofSeconds(7)).build()) {
            client.initialize();
            assertThrows(IllegalStateException.class, () -> new CatalogCheck(client));
            assertEquals(0, calls.get());
        } finally {
            server.stop(0);
        }
    }

    private static HttpServer serve(AtomicInteger calls, String slugType) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/mcp", exchange -> respond(exchange, calls, slugType));
        server.start();
        return server;
    }

    private static void respond(HttpExchange exchange, AtomicInteger calls, String slugType) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("POST")) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            var request = JSON.readTree(exchange.getRequestBody());
            if (request.path("method").asString().equals("notifications/initialized")) {
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            var result = switch (request.path("method").asString()) {
                case "initialize" -> JSON.readTree("""
                        {"protocolVersion":"2025-03-26","capabilities":{"tools":{}},
                         "serverInfo":{"name":"giky-fixture","version":"0.1.0"}}
                        """);
                case "tools/list" -> JSON.readTree("""
                        {"tools":[{"name":"get_model","description":"Resolve one saved model",
                         "inputSchema":{"type":"object","properties":{"slug":{"type":"%s"}},"required":["slug"]}},
                         {"name":"fixture_generate","description":"Synthetic disallowed tool","inputSchema":{"type":"object"}}]}
                        """.formatted(slugType));
                case "tools/call" -> {
                    calls.incrementAndGet();
                    var params = request.path("params");
                    if (!"get_model".equals(params.path("name").asString()) ||
                            !"fixture-video".equals(params.path("arguments").path("slug").asString())) {
                        throw new IllegalStateException("Unexpected method or argument");
                    }
                    var answer = JSON.createObjectNode();
                    answer.putArray("content").addObject().put("type", "text")
                            .put("text", "{\"slug\":\"fixture-video\"}");
                    yield answer;
                }
                default -> throw new IllegalStateException("Unexpected fixture request");
            };
            var envelope = JSON.createObjectNode().put("jsonrpc", "2.0");
            envelope.set("id", request.get("id"));
            envelope.set("result", result);
            byte[] bytes = envelope.toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
