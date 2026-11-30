package com.askdata.schema;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.askdata.config.AskDataProperties;

/**
 * Reads the allowed tables from the Oracle data dictionary and renders them as the
 * Spider-style DDL the English2SQL model was trained on, for example:
 *
 * <pre>
 * CREATE TABLE "orders" (
 * "order_id" INTEGER,
 * "customer_id" INTEGER,
 * "order_date" DATETIME,
 * PRIMARY KEY ("order_id"),
 * FOREIGN KEY ("customer_id") REFERENCES "customers"("customer_id")
 * );
 * </pre>
 *
 * The result is cached in memory after the first successful call (restart the app after a schema change).
 */
@Component
public class SchemaProvider {

    /** The schema as the model sees it, plus the identifiers the dialect adapter needs. */
    public record Schema(String ddl, Set<String> identifiers) {
    }

    record Column(String name, String type) {
    }

    record ForeignKey(String column, String refTable, String refColumn) {
    }

    record Table(String name, List<Column> columns, List<String> primaryKey, List<ForeignKey> foreignKeys) {
    }

    private static final String COLUMNS_SQL = """
            SELECT table_name, column_name, data_type, data_scale
              FROM user_tab_columns
             ORDER BY table_name, column_id""";

    /** Primary key ('P') and foreign key ('R') columns, with the referenced column for FKs. */
    private static final String CONSTRAINTS_SQL = """
            SELECT c.constraint_type, c.table_name, cc.column_name,
                   rc.table_name AS ref_table, rcc.column_name AS ref_column
              FROM user_constraints c
              JOIN user_cons_columns cc ON cc.constraint_name = c.constraint_name
              LEFT JOIN user_constraints rc ON rc.constraint_name = c.r_constraint_name
              LEFT JOIN user_cons_columns rcc ON rcc.constraint_name = rc.constraint_name
                                             AND rcc.position = cc.position
             WHERE c.constraint_type IN ('P', 'R')
             ORDER BY c.table_name, c.constraint_type, c.constraint_name, cc.position""";

    private final JdbcTemplate ownerJdbc;
    private final Set<String> allowedTables;
    private volatile Schema cached;

    public SchemaProvider(@Qualifier("ownerJdbcTemplate") JdbcTemplate ownerJdbc, AskDataProperties props) {
        this.ownerJdbc = ownerJdbc;
        this.allowedTables = props.allowedTables().stream()
                .map(t -> t.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    public Schema getSchema() {
        Schema schema = cached;
        if (schema == null) {
            schema = load();
            cached = schema;
        }
        return schema;
    }

    private Schema load() {
        Map<String, Table> tables = new LinkedHashMap<>();
        ownerJdbc.query(COLUMNS_SQL, rs -> {
            String table = lower(rs.getString("table_name"));
            if (allowedTables.contains(table)) {
                int scale = rs.getInt("data_scale"); // NULL reads as 0, which also means "whole number"
                tables.computeIfAbsent(table, t -> new Table(t, new ArrayList<>(), new ArrayList<>(), new ArrayList<>()))
                        .columns()
                        .add(new Column(lower(rs.getString("column_name")),
                                toSpiderType(rs.getString("data_type"), scale)));
            }
        });
        ownerJdbc.query(CONSTRAINTS_SQL, rs -> {
            Table table = tables.get(lower(rs.getString("table_name")));
            if (table == null) {
                return;
            }
            String column = lower(rs.getString("column_name"));
            if ("P".equals(rs.getString("constraint_type"))) {
                table.primaryKey().add(column);
            } else {
                table.foreignKeys().add(new ForeignKey(column,
                        lower(rs.getString("ref_table")), lower(rs.getString("ref_column"))));
            }
        });
        if (tables.isEmpty()) {
            throw new IllegalStateException("None of the allowed tables " + allowedTables
                    + " exist in the database. Did the init scripts run?");
        }

        List<Table> ordered = new ArrayList<>(tables.values());
        return new Schema(render(ordered), identifiers(ordered));
    }

    /** Oracle type to the small set of type names used in the Spider training data. */
    static String toSpiderType(String oracleType, int scale) {
        String type = oracleType.toUpperCase(Locale.ROOT);
        if (type.equals("NUMBER") || type.equals("INTEGER")) {
            return scale > 0 ? "REAL" : "INTEGER";
        }
        if (type.equals("FLOAT") || type.startsWith("BINARY_")) {
            return "REAL";
        }
        if (type.equals("DATE") || type.startsWith("TIMESTAMP")) {
            return "DATETIME";
        }
        return "TEXT";
    }

    static String render(List<Table> tables) {
        List<String> statements = new ArrayList<>();
        for (Table table : tables) {
            List<String> lines = new ArrayList<>();
            for (Column column : table.columns()) {
                lines.add(quote(column.name()) + " " + column.type());
            }
            if (!table.primaryKey().isEmpty()) {
                lines.add("PRIMARY KEY (" + table.primaryKey().stream()
                        .map(SchemaProvider::quote).collect(Collectors.joining(", ")) + ")");
            }
            for (ForeignKey fk : table.foreignKeys()) {
                lines.add("FOREIGN KEY (" + quote(fk.column()) + ") REFERENCES "
                        + quote(fk.refTable()) + "(" + quote(fk.refColumn()) + ")");
            }
            statements.add("CREATE TABLE " + quote(table.name()) + " (\n"
                    + String.join(",\n", lines) + "\n);");
        }
        return String.join("\n\n", statements);
    }

    static Set<String> identifiers(List<Table> tables) {
        Set<String> ids = new HashSet<>();
        for (Table table : tables) {
            ids.add(table.name());
            table.columns().forEach(c -> ids.add(c.name()));
        }
        return Set.copyOf(ids);
    }

    private static String quote(String identifier) {
        return "\"" + identifier + "\"";
    }

    private static String lower(String s) {
        return s == null ? null : s.toLowerCase(Locale.ROOT);
    }
}
