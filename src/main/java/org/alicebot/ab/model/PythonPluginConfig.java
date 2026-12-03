package org.alicebot.ab.model;

/**
 * Connection settings for the remote Python plugin runner server.
 */
public record PythonPluginConfig(String url, String token, int timeoutSeconds) {
}
