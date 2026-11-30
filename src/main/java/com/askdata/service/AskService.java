package com.askdata.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import com.askdata.api.dto.AskResponse;
import com.askdata.api.dto.HistoryEntry;
import com.askdata.api.dto.StatsResponse;
import com.askdata.config.AskDataProperties;
import com.askdata.exception.AskDataException;
import com.askdata.exception.QueryExecutionException;
import com.askdata.exception.UnsafeSqlException;
import com.askdata.generator.SqlGenerator;
import com.askdata.repository.AuditRepository;
import com.askdata.repository.AuditRepository.AuditRecord;
import com.askdata.repository.QueryRepository;
import com.askdata.repository.QueryRepository.QueryResult;
import com.askdata.schema.SchemaProvider;
import com.askdata.schema.SchemaProvider.Schema;
import com.askdata.sql.OracleDialectAdapter;
import com.askdata.sql.SqlValidator;

/**
 * The /ask flow:
 * <ol>
 *   <li>get the schema DDL (cached)</li>
 *   <li>ask the model for SQL</li>
 *   <li>rewrite SQLite-isms for Oracle</li>
 *   <li>safety-check the rewritten SQL</li>
 *   <li>run it as the read-only user</li>
 *   <li>log the outcome through QUERY_AUDIT_PKG, success or failure</li>
 * </ol>
 */
@Service
public class AskService {

    private static final Logger log = LoggerFactory.getLogger(AskService.class);

    private final SchemaProvider schemaProvider;
    private final SqlGenerator generator;
    private final OracleDialectAdapter dialectAdapter;
    private final SqlValidator validator;
    private final QueryRepository queryRepository;
    private final AuditRepository auditRepository;
    private final int historyLimit;

    public AskService(SchemaProvider schemaProvider, SqlGenerator generator,
                      OracleDialectAdapter dialectAdapter, SqlValidator validator,
                      QueryRepository queryRepository, AuditRepository auditRepository,
                      AskDataProperties props) {
        this.schemaProvider = schemaProvider;
        this.generator = generator;
        this.dialectAdapter = dialectAdapter;
        this.validator = validator;
        this.queryRepository = queryRepository;
        this.auditRepository = auditRepository;
        this.historyLimit = props.historyLimit();
    }

    public AskResponse ask(String question) {
        long start = System.nanoTime();
        String generatedSql = null;
        String oracleSql = null;
        try {
            Schema schema = schemaProvider.getSchema();
            generatedSql = generator.generate(question, schema.ddl());
            oracleSql = dialectAdapter.adapt(generatedSql, schema.identifiers());
            validator.validate(oracleSql);
            QueryResult result = queryRepository.run(oracleSql);

            long latencyMs = millisSince(start);
            Long auditId = audit(new AuditRecord(question, generatedSql, oracleSql,
                    QueryStatus.SUCCESS.name(), result.rows().size(), latencyMs, null));
            return new AskResponse(question, generator.name(), generatedSql, oracleSql,
                    result.columns(), result.rows(), result.rows().size(), latencyMs,
                    QueryStatus.SUCCESS.name(), auditId);

        } catch (AskDataException e) {
            QueryStatus status = statusFor(e);
            // executed_sql is only filled in when the SQL was actually sent to Oracle.
            String executedSql = status == QueryStatus.EXECUTION_FAILED ? oracleSql : null;
            audit(new AuditRecord(question, generatedSql, executedSql,
                    status.name(), null, millisSince(start), e.getMessage()));
            throw e;
        }
    }

    public List<HistoryEntry> history() {
        return auditRepository.recent(historyLimit);
    }

    public StatsResponse stats() {
        return auditRepository.stats();
    }

    static QueryStatus statusFor(AskDataException e) {
        if (e instanceof UnsafeSqlException) {
            return QueryStatus.REJECTED;
        }
        if (e instanceof QueryExecutionException) {
            return QueryStatus.EXECUTION_FAILED;
        }
        return QueryStatus.GENERATION_FAILED;
    }

    /** A broken audit log must not hide the answer from the caller, so failures are only logged. */
    private Long audit(AuditRecord record) {
        try {
            return auditRepository.log(record);
        } catch (DataAccessException e) {
            log.warn("Could not write audit record for question '{}': {}", record.question(), e.getMessage());
            return null;
        }
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
