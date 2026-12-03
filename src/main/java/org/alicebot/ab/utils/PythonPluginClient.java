package org.alicebot.ab.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.alicebot.ab.AlicebotContext;
import org.alicebot.ab.model.PythonPluginConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP client for executing Python plugins hosted by sprint-python-plugins.
 */
public final class PythonPluginClient {

    private static final Logger log = LoggerFactory.getLogger(PythonPluginClient.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private static volatile String baseUrl = resolveBaseUrl();
    private static volatile String internalToken = resolveToken();
    private static volatile Duration requestTimeout = resolveTimeout();

    private PythonPluginClient() {
    }

    /**
     * Overrides the Python plugin server connection settings at runtime.
     */
    public static void configure(String url, String token, Duration timeout) {
        if (url != null && !url.isBlank()) {
            baseUrl = stripTrailingSlash(url.trim());
        }
        if (token != null) {
            internalToken = token.trim();
        }
        if (timeout != null && !timeout.isNegative() && !timeout.isZero()) {
            requestTimeout = timeout;
        }
        log.info("Configured PythonPluginClient baseUrl={} timeout={}s authEnabled={}",
                baseUrl, requestTimeout.toSeconds(), !internalToken.isEmpty());
    }

    /**
     * Resets configuration back to system properties / environment variables / defaults.
     */
    public static void resetConfiguration() {
        baseUrl = resolveBaseUrl();
        internalToken = resolveToken();
        requestTimeout = resolveTimeout();
    }

    /**
     * Executes a Python plugin via POST /execute on the Python plugin server.
     */
    public static String execute(String file, String className, String methodName, String parameter, String sessionId) {
        String pluginFileName = extractFileName(file);
        String out;

        ResolvedConfig config = resolveEffectiveConfig();

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("file", pluginFileName);
            payload.put("class", className);
            payload.put("method", methodName);
            payload.put("parameter", parameter != null ? parameter : "");
            payload.put("sessionId", sessionId != null ? sessionId : "");

            String body = OBJECT_MAPPER.writeValueAsString(payload);

            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(config.url + "/execute"))
                    .timeout(config.timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));

            if (!config.token.isEmpty()) {
                requestBuilder.header("X-Internal-Token", config.token);
            }

            HttpResponse<String> response = HTTP_CLIENT.send(
                    requestBuilder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() >= 400) {
                out = "ERR HTTP " + response.statusCode() + ": " + response.body();
                log.error("{} : callPythonPlugin file: {} method: {} HTTP ERROR: {}",
                        sessionId, pluginFileName, methodName, out);
                return out;
            }

            JsonNode root = OBJECT_MAPPER.readTree(response.body());
            boolean ok = root.path("ok").asBoolean(false);
            if (!ok) {
                String error = root.path("error").asText("Unknown Python plugin error");
                out = "ERR " + error;
                log.error("{} : callPythonPlugin file: {} method: {} ERROR: {}",
                        sessionId, pluginFileName, methodName, out);
                return out;
            }

            JsonNode resultNode = root.get("result");
            out = (resultNode == null || resultNode.isNull()) ? "" : resultNode.asText();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            out = "ERR " + ex.getMessage();
            log.error("{} : callPythonPlugin file: {} parameter: {} INTERRUPTED",
                    sessionId, pluginFileName, parameter, ex);
        } catch (Exception ex) {
            String message = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            out = "ERR " + message;
            log.error("{} : callPythonPlugin file: {} parameter: {} ERROR",
                    sessionId, pluginFileName, parameter, ex);
        }

        log.info("{} : callPythonPlugin request parameter: {} method: {} plugin response: {}",
                sessionId, parameter, methodName, out);
        return out;
    }

    private static ResolvedConfig resolveEffectiveConfig() {
        AlicebotContextProvider provider = AlicebotContext.getProvider();
        if (provider != null) {
            try {
                PythonPluginConfig ctxConfig = provider.getPythonPluginConfig();
                if (ctxConfig != null && ctxConfig.url() != null && !ctxConfig.url().isBlank()) {
                    String url = stripTrailingSlash(ctxConfig.url().trim());
                    String token = ctxConfig.token() != null ? ctxConfig.token().trim() : "";
                    Duration timeout = ctxConfig.timeoutSeconds() > 0
                            ? Duration.ofSeconds(ctxConfig.timeoutSeconds())
                            : requestTimeout;
                    return new ResolvedConfig(url, token, timeout);
                }
            } catch (Exception ex) {
                log.warn("Failed to read PythonPluginConfig from AlicebotContextProvider, falling back to local config", ex);
            }
        }
        return new ResolvedConfig(baseUrl, internalToken, requestTimeout);
    }

    private record ResolvedConfig(String url, String token, Duration timeout) {
    }

    private static String extractFileName(String file) {
        if (file == null || file.isBlank()) {
            return "";
        }
        String normalized = file.replace("\\", "/");
        return Paths.get(normalized).getFileName().toString();
    }

    private static String resolveBaseUrl() {
        String value = System.getProperty("python.plugin.url");
        if (value == null || value.isBlank()) {
            value = System.getenv("PYTHON_PLUGIN_URL");
        }
        if (value == null || value.isBlank()) {
            value = "http://localhost:8000";
        }
        return stripTrailingSlash(value.trim());
    }

    private static String resolveToken() {
        String value = System.getProperty("python.plugin.token");
        if (value == null) {
            value = System.getenv("PYTHON_PLUGIN_TOKEN");
        }
        return value != null ? value.trim() : "";
    }

    private static Duration resolveTimeout() {
        String value = System.getProperty("python.plugin.timeoutSeconds");
        if (value == null || value.isBlank()) {
            value = System.getenv("PYTHON_PLUGIN_TIMEOUT_SECONDS");
        }
        if (value != null && !value.isBlank()) {
            try {
                long seconds = Long.parseLong(value.trim());
                if (seconds > 0) {
                    return Duration.ofSeconds(seconds);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return Duration.ofSeconds(10);
    }

    private static String stripTrailingSlash(String url) {
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
}
