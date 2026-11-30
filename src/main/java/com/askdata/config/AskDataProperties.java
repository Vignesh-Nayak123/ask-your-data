package com.askdata.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed view of the {@code askdata.*} settings in application.yml.
 * The two datasources are bound separately in {@link DataSourceConfig}.
 */
@ConfigurationProperties(prefix = "askdata")
public record AskDataProperties(
        String generator,
        List<String> allowedTables,
        int maxRows,
        int queryTimeoutSeconds,
        int historyLimit,
        ModelServer english2sql,
        Gateway gateway) {

    /** The English2SQL FastAPI server (app/server.py). */
    public record ModelServer(String baseUrl, int timeoutSeconds) {
    }

    /** The OpenAI-compatible Ollama gateway. */
    public record Gateway(String baseUrl, String model, String apiKey, int timeoutSeconds) {
    }
}
