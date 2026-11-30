package com.askdata.api.dto;

import java.util.List;
import java.util.Map;

/**
 * Result of a successful /api/v1/ask call.
 *
 * @param generatedSql SQL exactly as the model wrote it (SQLite style)
 * @param executedSql  SQL after the Oracle dialect rewrite, as it ran
 * @param latencyMs    total time for generate + check + run, in milliseconds
 * @param auditId      id of the QUERY_AUDIT row for this request (null if logging failed)
 */
public record AskResponse(
        String question,
        String generator,
        String generatedSql,
        String executedSql,
        List<String> columns,
        List<Map<String, Object>> rows,
        int rowCount,
        long latencyMs,
        String status,
        Long auditId) {
}
