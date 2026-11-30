package com.askdata.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.askdata.exception.ModelUnavailableException;
import com.askdata.exception.SqlGenerationException;

/** Checks the JSON sent to, and read from, the two model APIs without starting them. */
class HttpGeneratorsTest {

    private static final String DDL = "CREATE TABLE \"customers\" (\n\"name\" TEXT\n);";

    @Test
    void english2sqlSendsTheDocumentedRequestAndReadsSql() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://model");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://model/api/generate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.question").value("How many customers?"))
                .andExpect(jsonPath("$.schema_text").value(DDL))
                .andExpect(jsonPath("$.self_correct").value(false))
                .andRespond(withSuccess("""
                        {"sql": " SELECT count(*) FROM customers ", "attempts": 1,
                         "elapsed_s": 0.8, "error": null, "executed": false}""",
                        MediaType.APPLICATION_JSON));

        String sql = new English2SqlGenerator(builder.build()).generate("How many customers?", DDL);

        assertThat(sql).isEqualTo("SELECT count(*) FROM customers");
        server.verify();
    }

    @Test
    void english2sql503MeansModelUnavailable() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://model");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://model/api/generate"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                        .body("{\"detail\": \"model not ready (loading)\"}")
                        .contentType(MediaType.APPLICATION_JSON));

        English2SqlGenerator generator = new English2SqlGenerator(builder.build());

        assertThatThrownBy(() -> generator.generate("q", DDL)).isInstanceOf(ModelUnavailableException.class);
    }

    @Test
    void english2sqlEmptySqlIsAGenerationFailure() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://model");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://model/api/generate"))
                .andRespond(withSuccess("{\"sql\": \"\", \"error\": null}", MediaType.APPLICATION_JSON));

        English2SqlGenerator generator = new English2SqlGenerator(builder.build());

        assertThatThrownBy(() -> generator.generate("q", DDL)).isInstanceOf(SqlGenerationException.class);
    }

    @Test
    void gatewaySendsSystemPromptAndStripsCodeFence() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://gateway");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://gateway/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.model").value("llama3.2:3b"))
                .andExpect(jsonPath("$.stream").value(false))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value(PromptTemplates.SYSTEM_PROMPT))
                .andExpect(jsonPath("$.messages[1].content")
                        .value("Database schema:\n" + DDL + "\n\nQuestion: How many customers?"))
                .andRespond(withSuccess("""
                        {"choices": [{"index": 0, "message": {"role": "assistant",
                          "content": "```sql\\nSELECT count(*) FROM customers;\\n```"}}]}""",
                        MediaType.APPLICATION_JSON));

        String sql = new GatewaySqlGenerator(builder.build(), "llama3.2:3b").generate("How many customers?", DDL);

        assertThat(sql).isEqualTo("SELECT count(*) FROM customers;");
        server.verify();
    }
}
