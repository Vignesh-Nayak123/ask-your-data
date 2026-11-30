package com.askdata.repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

import com.askdata.api.dto.HistoryEntry;
import com.askdata.api.dto.StatsResponse;

/**
 * Talks to the audit trail as the schema owner ASKDATA.
 * Writes and stats go through the PL/SQL package QUERY_AUDIT_PKG; history is a plain SELECT.
 */
@Repository
public class AuditRepository {

    /** One row for the audit log, before it is saved. */
    public record AuditRecord(String question, String generatedSql, String executedSql,
                              String status, Integer rowCount, long latencyMs, String errorMessage) {
    }

    private static final String HISTORY_SQL = """
            SELECT audit_id, created_at, question, generated_sql, executed_sql,
                   status, row_count, latency_ms, error_message
              FROM query_audit
             ORDER BY audit_id DESC
             FETCH FIRST ? ROWS ONLY""";

    private final JdbcTemplate ownerJdbc;
    private final SimpleJdbcCall logRequestCall;
    private final SimpleJdbcCall getStatsCall;

    public AuditRepository(@Qualifier("ownerJdbcTemplate") JdbcTemplate ownerJdbc) {
        this.ownerJdbc = ownerJdbc;

        // Parameters are declared explicitly, so Spring does not need to read
        // the procedure's metadata from the data dictionary on first use.
        this.logRequestCall = new SimpleJdbcCall(ownerJdbc)
                .withCatalogName("QUERY_AUDIT_PKG")
                .withProcedureName("LOG_REQUEST")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_QUESTION", java.sql.Types.VARCHAR),
                        new SqlParameter("P_GENERATED_SQL", java.sql.Types.VARCHAR),
                        new SqlParameter("P_EXECUTED_SQL", java.sql.Types.VARCHAR),
                        new SqlParameter("P_STATUS", java.sql.Types.VARCHAR),
                        new SqlParameter("P_ROW_COUNT", java.sql.Types.NUMERIC),
                        new SqlParameter("P_LATENCY_MS", java.sql.Types.NUMERIC),
                        new SqlParameter("P_ERROR_MESSAGE", java.sql.Types.VARCHAR),
                        new SqlOutParameter("P_AUDIT_ID", java.sql.Types.NUMERIC));

        this.getStatsCall = new SimpleJdbcCall(ownerJdbc)
                .withCatalogName("QUERY_AUDIT_PKG")
                .withProcedureName("GET_STATS")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlOutParameter("P_TOTAL", java.sql.Types.NUMERIC),
                        new SqlOutParameter("P_SUCCESS", java.sql.Types.NUMERIC),
                        new SqlOutParameter("P_REJECTED", java.sql.Types.NUMERIC),
                        new SqlOutParameter("P_FAILED", java.sql.Types.NUMERIC),
                        new SqlOutParameter("P_SUCCESS_RATE", java.sql.Types.NUMERIC),
                        new SqlOutParameter("P_AVG_LATENCY_MS", java.sql.Types.NUMERIC));
    }

    /** Calls QUERY_AUDIT_PKG.LOG_REQUEST and returns the new audit_id. */
    public long log(AuditRecord record) {
        MapSqlParameterSource in = new MapSqlParameterSource()
                .addValue("P_QUESTION", record.question())
                .addValue("P_GENERATED_SQL", record.generatedSql())
                .addValue("P_EXECUTED_SQL", record.executedSql())
                .addValue("P_STATUS", record.status())
                .addValue("P_ROW_COUNT", record.rowCount())
                .addValue("P_LATENCY_MS", record.latencyMs())
                .addValue("P_ERROR_MESSAGE", record.errorMessage());
        Map<String, Object> out = logRequestCall.execute(in);
        return ((Number) out.get("P_AUDIT_ID")).longValue();
    }

    /** Calls QUERY_AUDIT_PKG.GET_STATS. */
    public StatsResponse stats() {
        Map<String, Object> out = getStatsCall.execute(new MapSqlParameterSource());
        return new StatsResponse(
                asLong(out.get("P_TOTAL")),
                asLong(out.get("P_SUCCESS")),
                asLong(out.get("P_REJECTED")),
                asLong(out.get("P_FAILED")),
                asDouble(out.get("P_SUCCESS_RATE")),
                asLong(out.get("P_AVG_LATENCY_MS")));
    }

    /** The most recent audited requests, newest first. */
    public List<HistoryEntry> recent(int limit) {
        return ownerJdbc.query(HISTORY_SQL, (rs, rowNum) -> new HistoryEntry(
                rs.getLong("audit_id"),
                toIso(rs.getTimestamp("created_at")),
                rs.getString("question"),
                rs.getString("generated_sql"),
                rs.getString("executed_sql"),
                rs.getString("status"),
                rs.getObject("row_count") == null ? null : rs.getInt("row_count"),
                rs.getLong("latency_ms"),
                rs.getString("error_message")), limit);
    }

    private static String toIso(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime().toString();
    }

    private static long asLong(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    private static double asDouble(Object value) {
        return value == null ? 0 : ((Number) value).doubleValue();
    }
}
