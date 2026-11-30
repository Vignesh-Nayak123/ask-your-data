package com.askdata.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.askdata.api.dto.AskRequest;
import com.askdata.api.dto.AskResponse;
import com.askdata.api.dto.HistoryEntry;
import com.askdata.api.dto.StatsResponse;
import com.askdata.service.AskService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Ask your data")
public class AskController {

    private final AskService askService;

    public AskController(AskService askService) {
        this.askService = askService;
    }

    @PostMapping("/ask")
    @Operation(summary = "Answer a plain-English question with SQL run on Oracle",
            description = "422 = the SQL was rejected by the safety checks or failed in Oracle; "
                    + "502 = the model returned no usable SQL; 503 = the model is not reachable or still loading.")
    public AskResponse ask(@Valid @RequestBody AskRequest request) {
        return askService.ask(request.question().strip());
    }

    @GetMapping("/history")
    @Operation(summary = "Most recent audited requests, newest first")
    public List<HistoryEntry> history() {
        return askService.history();
    }

    @GetMapping("/stats")
    @Operation(summary = "Totals and success rate, computed by QUERY_AUDIT_PKG.GET_STATS")
    public StatsResponse stats() {
        return askService.stats();
    }
}
