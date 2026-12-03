package org.alicebot.ab.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.alicebot.ab.AlicebotContext;
import org.alicebot.ab.llm.LlmProviderConfig;
import org.alicebot.ab.model.Param;
import org.alicebot.ab.model.PythonPluginConfig;
import org.alicebot.ab.model.Report;
import org.alicebot.ab.model.block.AliceBotLlmModelMapper;
import org.alicebot.ab.model.block.LlmType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PythonPluginClientTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    public void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        AlicebotContext.setProvider(null);
        PythonPluginClient.resetConfiguration();
    }

    @Test
    public void testExecutesPythonPluginViaSprintUtilsAndSendsToken() throws IOException {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        AtomicReference<String> capturedToken = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/execute", exchange -> {
            capturedToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"ok\":true,\"result\":\"Echo (s1): Test\",\"error\":null}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        int port = server.getAddress().getPort();
        SprintUtils.configurePythonPluginServer("http://127.0.0.1:" + port, "secret-token", Duration.ofSeconds(5));

        String result = SprintUtils.callPlugin("example_plugin.py", "ExamplePlugin", "echo", "Test", "s1");

        assertEquals("Echo (s1): Test", result);
        assertEquals("secret-token", capturedToken.get());

        JsonNode reqJson = OBJECT_MAPPER.readTree(capturedBody.get());
        assertEquals("example_plugin.py", reqJson.get("file").asText());
        assertEquals("ExamplePlugin", reqJson.get("class").asText());
        assertEquals("echo", reqJson.get("method").asText());
        assertEquals("Test", reqJson.get("parameter").asText());
        assertEquals("s1", reqJson.get("sessionId").asText());
    }

    @Test
    public void testStripsDirectoryPrefixFromPythonPluginPath() throws IOException {
        AtomicReference<String> capturedFile = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/execute", exchange -> {
            JsonNode reqJson = OBJECT_MAPPER.readTree(exchange.getRequestBody().readAllBytes());
            capturedFile.set(reqJson.get("file").asText());
            byte[] resp = "{\"ok\":true,\"result\":\"ok\",\"error\":null}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        SprintUtils.configurePythonPluginServer("http://127.0.0.1:" + server.getAddress().getPort(), "", Duration.ofSeconds(5));

        String result = SprintUtils.callPlugin("/app/lib/my_plugin.py", null, "run", "arg", "s2");
        assertEquals("ok", result);
        assertEquals("my_plugin.py", capturedFile.get());
    }

    @Test
    public void testReturnsErrPrefixWhenPythonPluginFails() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/execute", exchange -> {
            byte[] resp = "{\"ok\":false,\"result\":null,\"error\":\"Unknown method: bad\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        SprintUtils.configurePythonPluginServer("http://127.0.0.1:" + server.getAddress().getPort(), "", Duration.ofSeconds(5));

        String result = SprintUtils.callPlugin("example_plugin.py", "ExamplePlugin", "bad", "x", "s3");
        assertEquals("ERR Unknown method: bad", result);
    }

    @Test
    public void testReturnsErrPrefixWhenServerUnreachable() {
        SprintUtils.configurePythonPluginServer("http://127.0.0.1:1", "", Duration.ofSeconds(2));

        String result = SprintUtils.callPlugin("example_plugin.py", "ExamplePlugin", "echo", "x", "s4");
        assertTrue(result.startsWith("ERR "), "Expected ERR prefix, got: " + result);
    }

    @Test
    public void testUsesConfigFromAlicebotContextProvider() throws IOException {
        AtomicReference<String> capturedToken = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/execute", exchange -> {
            capturedToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            byte[] resp = "{\"ok\":true,\"result\":\"from-context\",\"error\":null}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        int port = server.getAddress().getPort();
        AlicebotContext.setProvider(new AlicebotContextProvider() {
            @Override public Map<String, String> getSessionData(String sessionId) { return Map.of(); }
            @Override public void updateSessionData(String sessionId, Map<String, String> data) {}
            @Override public String getDbSelect(String reportName, Set<Param> params) { return null; }
            @Override public void reportSave(String name, String symbol, Report report, String sessionId) {}
            @Override public String getRecordStatus(String parameter) { return null; }
            @Override public String getRecord(String parameter) { return null; }
            @Override public String updateRecord(String parameter) { return null; }
            @Override public String updateRecordStatus(String parameter) { return null; }
            @Override public Long getRecordId(String campaignName, String phoneNum) { return null; }
            @Override public List<String> getcampaigns(String phoneNum, boolean active) { return List.of(); }
            @Override public LlmProviderConfig getLlmProviderConfig(LlmType llmType, String botName, String symbol) { return null; }
            @Override public AliceBotLlmModelMapper getLlmModelMapper(String modelLabel, String symbol) { return null; }
            @Override public PythonPluginConfig getPythonPluginConfig() {
                return new PythonPluginConfig("http://127.0.0.1:" + port, "ctx-token", 5);
            }
        });

        try {
            String result = SprintUtils.callPlugin("example_plugin.py", "ExamplePlugin", "echo", "x", "s5");
            assertEquals("from-context", result);
            assertEquals("ctx-token", capturedToken.get());
        } finally {
            tearDown();
        }
    }
}
