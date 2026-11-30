package com.askdata.generator;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.askdata.exception.ModelUnavailableException;
import com.askdata.exception.SqlGenerationException;

/**
 * Asks a general LLM through the Ollama gateway (OpenAI-compatible API) to write the SQL,
 * using the same system prompt the fine-tuned model was trained with.
 *
 * <pre>
 * POST /v1/chat/completions {"model": "...", "messages": [...], "temperature": 0, "stream": false}
 * 200 -> {"choices": [{"message": {"role": "assistant", "content": "SELECT ..."}}], ...}
 * </pre>
 */
public class GatewaySqlGenerator implements SqlGenerator {

    private final RestClient restClient;
    private final String model;

    /** The RestClient should already carry the base URL, timeouts and, if needed, the API key. */
    public GatewaySqlGenerator(RestClient restClient, String model) {
        this.restClient = restClient;
        this.model = model;
    }

    record Message(String role, String content) {
    }

    record ChatRequest(String model, List<Message> messages, double temperature, boolean stream) {
    }

    record Choice(Message message) {
    }

    record ChatResponse(List<Choice> choices) {
    }

    @Override
    public String generate(String question, String schemaDdl) {
        ChatRequest request = new ChatRequest(model, List.of(
                new Message("system", PromptTemplates.SYSTEM_PROMPT),
                new Message("user", PromptTemplates.userMessage(schemaDdl, question))),
                0.0, false);

        ChatResponse response;
        try {
            response = restClient.post()
                    .uri("/v1/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(ChatResponse.class);
        } catch (ResourceAccessException e) {
            throw new ModelUnavailableException("LLM gateway is not reachable (" + e.getMostSpecificCause() + ")", e);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
                throw new ModelUnavailableException("LLM gateway is busy or not ready (HTTP 503)", e);
            }
            throw new SqlGenerationException(
                    "LLM gateway returned HTTP " + e.getStatusCode().value() + ": "
                            + e.getResponseBodyAsString(), e);
        }

        if (response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().get(0).message() == null) {
            throw new SqlGenerationException("LLM gateway returned no choices");
        }
        String sql = PromptTemplates.stripCodeFence(response.choices().get(0).message().content());
        if (sql == null || sql.isBlank()) {
            throw new SqlGenerationException("LLM gateway returned an empty answer");
        }
        return sql;
    }

    @Override
    public String name() {
        return "gateway:" + model;
    }
}
