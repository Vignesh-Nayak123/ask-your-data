package com.askdata.api;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.askdata.api.dto.AskResponse;
import com.askdata.exception.ModelUnavailableException;
import com.askdata.exception.UnsafeSqlException;
import com.askdata.service.AskService;

/** HTTP layer only: request validation and the JSON error shape. */
@WebMvcTest(AskController.class)
class AskControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AskService askService;

    @Test
    void returnsRowsAsJson() throws Exception {
        when(askService.ask("How many customers are there?")).thenReturn(new AskResponse(
                "How many customers are there?", "stub", "SELECT count(*) FROM customers",
                "SELECT count(*) FROM customers", List.of("count(*)"), List.of(Map.of("count(*)", 10)),
                1, 12, "SUCCESS", 7L));

        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"  How many customers are there?  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.rows[0]['count(*)']").value(10))
                .andExpect(jsonPath("$.auditId").value(7));
    }

    @Test
    void blankQuestionIs400() throws Exception {
        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\": \" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("question must not be blank"));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
    }

    @Test
    void rejectedSqlIs422AndShowsTheSql() throws Exception {
        when(askService.ask(anyString())).thenThrow(
                new UnsafeSqlException("Only SELECT queries are allowed", "DELETE FROM customers"));

        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\": \"delete all customers\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("SQL_REJECTED"))
                .andExpect(jsonPath("$.sql").value("DELETE FROM customers"))
                .andExpect(jsonPath("$.path").value("/api/v1/ask"));
    }

    @Test
    void modelDownIs503() throws Exception {
        when(askService.ask(anyString())).thenThrow(new ModelUnavailableException("not reachable", null));

        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\": \"x\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("MODEL_UNAVAILABLE"))
                .andExpect(jsonPath("$.sql").doesNotExist());
    }
}
