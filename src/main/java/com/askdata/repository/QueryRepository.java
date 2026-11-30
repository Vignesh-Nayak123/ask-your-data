package com.askdata.repository;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.askdata.exception.QueryExecutionException;

/**
 * Runs already-validated SELECT statements as the read-only user ASKDATA_RO.
 * The JdbcTemplate caps the number of rows and the query time (see DataSourceConfig).
 */
@Repository
public class QueryRepository {

    /** Column names in result order, and each row as column name to value. */
    public record QueryResult(List<String> columns, List<Map<String, Object>> rows) {
    }

    private final JdbcTemplate queryJdbc;

    public QueryRepository(@Qualifier("queryJdbcTemplate") JdbcTemplate queryJdbc) {
        this.queryJdbc = queryJdbc;
    }

    public QueryResult run(String sql) {
        try {
            return queryJdbc.query(sql, QueryRepository::readAll);
        } catch (DataAccessException e) {
            String reason = e.getMostSpecificCause().getMessage();
            throw new QueryExecutionException("Oracle could not run the SQL: " + reason, sql, e);
        }
    }

    private static QueryResult readAll(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        List<String> columns = new ArrayList<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            String label = meta.getColumnLabel(i).toLowerCase(Locale.ROOT);
            // SELECT a.name, b.name gives two "name" columns; keep both in the row map.
            String unique = label;
            for (int n = 2; columns.contains(unique); n++) {
                unique = label + "_" + n;
            }
            columns.add(unique);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        while (rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= columns.size(); i++) {
                row.put(columns.get(i - 1), toJsonFriendly(rs.getObject(i)));
            }
            rows.add(row);
        }
        return new QueryResult(columns, rows);
    }

    /** Oracle DATE comes back as a Timestamp; send it as ISO text, not epoch millis. */
    private static Object toJsonFriendly(Object value) {
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime().toString();
        }
        return value;
    }
}
