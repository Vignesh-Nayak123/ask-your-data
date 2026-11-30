package com.askdata.api.dto;

/** One row of the QUERY_AUDIT table. */
public record HistoryEntry(
        long auditId,
        String createdAt,
        String question,
        String generatedSql,
        String executedSql,
        String status,
        Integer rowCount,
        long latencyMs,
        String errorMessage) {
}
