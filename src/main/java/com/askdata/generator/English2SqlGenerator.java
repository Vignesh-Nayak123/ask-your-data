package com.askdata.generator;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.askdata.exception.ModelUnavailableException;
import com.askdata.exception.SqlGenerationException;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Calls the fine-tuned English2SQL model server (app/server.py in the EnglishToSql repo).
 *
 * <pre>
 * POST /api/generate  {"question": "...", "schema_text": "CREATE TABLE ...", "self_correct": false}
 * 200 -> {"sql": "...", "elapsed_s": 1.2, "attempts": 1, "error": null, ...}
 * 503 -> model still loading
 * </pre>
 *
 * self_correct is false because that server can only self-correct against its own
 * SQLite databases. Here the SQL runs on Oracle, on the Java side.
 */
public class English2SqlGenerator implements SqlGenerator {

    private final RestClient restClient;

    /** The RestClient should already carry the base URL and timeouts. */
    public English2SqlGenerator(RestClient restClient) {
        this.restClient = restClient;
    }

    record GenerateRequest(
            String question,
            @JsonProperty("schema_text") String schemaText,
            @JsonProperty("self_correct") boolean selfCorrect) {
    }

    record GenerateResponse(
            String sql,
            @JsonProperty("elapsed_s") Double elapsedSeconds,
            Integer attempts,
            String error) {
    }

    @Override
    public String generate(String question, String schemaDdl) {
        GenerateResponse response;
        try {
            response = restClient.post()
                    .uri("/api/generate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new GenerateRequest(question, schemaDdl, false))
                    .retrieve()
                    .body(GenerateResponse.class);
        } catch (ResourceAccessException e) {
            throw new ModelUnavailableException("English2SQL server is not reachable (" + e.getMostSpecificCause() + ")", e);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
                throw new ModelUnavailableException("English2SQL model is not ready yet (HTTP 503)", e);
            }
            throw new SqlGenerationException(
                    "English2SQL server returned HTTP " + e.getStatusCode().value() + ": "
                            + e.getResponseBodyAsString(), e);
        }

        if (response == null || response.sql() == null || response.sql().isBlank()) {
            String detail = response == null ? "empty response" : String.valueOf(response.error());
            throw new SqlGenerationException("English2SQL returned no SQL (" + detail + ")");
        }
        return response.sql().strip();
    }

    @Override
    public String name() {
        return "english2sql";
    }
}
