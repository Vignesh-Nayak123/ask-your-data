package com.askdata.sql;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.askdata.config.AskDataProperties;
import com.askdata.exception.UnsafeSqlException;

/**
 * Safety checks on model-generated SQL before it reaches Oracle.
 *
 * <p>Rules, checked in this order:
 * <ol>
 *   <li>not empty; one trailing semicolon is tolerated</li>
 *   <li>no comments ({@code --} or {@code /* *}{@code /}) and no unterminated string literal</li>
 *   <li>exactly one statement (no {@code ;} outside string literals)</li>
 *   <li>starts with SELECT or WITH</li>
 *   <li>no DDL / DML / PL/SQL keywords and no DBMS_ / UTL_ package calls</li>
 *   <li>every table after FROM or JOIN is on the allow-list (or is a WITH name),
 *       and none is schema-qualified</li>
 * </ol>
 *
 * <p>This is a deliberately simple token scanner, not a full SQL parser. It is the
 * first line of defence. The second is that the SQL runs as a read-only database
 * user that has SELECT on the allowed tables only.
 */
@Component
public class SqlValidator {

    private static final Set<String> FORBIDDEN_KEYWORDS = Set.of(
            "INSERT", "UPDATE", "DELETE", "MERGE", "UPSERT", "INTO",
            "CREATE", "ALTER", "DROP", "TRUNCATE", "RENAME", "COMMENT",
            "GRANT", "REVOKE", "COMMIT", "ROLLBACK", "SAVEPOINT", "LOCK",
            "BEGIN", "DECLARE", "EXEC", "EXECUTE", "CALL", "PRAGMA", "ATTACH");

    /** Words that end a table reference, so they are never taken as an alias. */
    private static final Set<String> CLAUSE_KEYWORDS = Set.of(
            "WHERE", "GROUP", "ORDER", "HAVING", "JOIN", "INNER", "LEFT", "RIGHT",
            "FULL", "OUTER", "CROSS", "NATURAL", "ON", "USING", "UNION", "INTERSECT",
            "MINUS", "EXCEPT", "FETCH", "OFFSET", "LIMIT", "CONNECT", "START", "WINDOW");

    /** Functions whose arguments use FROM without naming a table, e.g. EXTRACT(YEAR FROM d). */
    private static final Set<String> FROM_IN_ARGUMENT_FUNCTIONS = Set.of("EXTRACT", "TRIM", "SUBSTRING");

    private static final Pattern TOKEN = Pattern.compile(
            "\"[^\"]*\"|''|[A-Za-z_][A-Za-z0-9_$#]*|\\d+(?:\\.\\d+)?|<>|!=|<=|>=|\\|\\||\\S");

    private final Set<String> allowedTables;

    @Autowired
    public SqlValidator(AskDataProperties props) {
        this(Set.copyOf(props.allowedTables()));
    }

    public SqlValidator(Set<String> allowedTables) {
        this.allowedTables = allowedTables.stream()
                .map(t -> t.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Throws {@link UnsafeSqlException} if the SQL breaks any rule; returns normally otherwise. */
    public void validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new UnsafeSqlException("The generated SQL is empty", sql);
        }
        String body = stripOneTrailingSemicolon(sql.trim());
        String masked = maskStringLiterals(body, sql);

        if (masked.contains(";")) {
            throw new UnsafeSqlException("Only a single SQL statement is allowed", sql);
        }

        List<String> tokens = tokenize(masked);
        String first = tokens.isEmpty() ? "" : tokens.get(0).toUpperCase(Locale.ROOT);
        if (!first.equals("SELECT") && !first.equals("WITH")) {
            throw new UnsafeSqlException("Only SELECT queries are allowed", sql);
        }

        for (String token : tokens) {
            String upper = token.toUpperCase(Locale.ROOT);
            if (FORBIDDEN_KEYWORDS.contains(upper)) {
                throw new UnsafeSqlException("Keyword not allowed: " + upper, sql);
            }
            if (upper.startsWith("DBMS_") || upper.startsWith("UTL_")) {
                throw new UnsafeSqlException("Package calls are not allowed: " + upper, sql);
            }
        }

        Set<String> cteNames = findCteNames(tokens);
        for (String table : findTableReferences(tokens, sql)) {
            if (!allowedTables.contains(table) && !cteNames.contains(table)) {
                throw new UnsafeSqlException("Table not allowed: " + table, sql);
            }
        }
    }

    private static String stripOneTrailingSemicolon(String sql) {
        return sql.endsWith(";") ? sql.substring(0, sql.length() - 1).trim() : sql;
    }

    /**
     * Replaces every single-quoted string literal with {@code ''} so that text inside a
     * literal (for example {@code 'drop; delete'}) is never mistaken for SQL.
     * Also rejects comments and unterminated literals.
     */
    static String maskStringLiterals(String body, String originalSql) {
        StringBuilder out = new StringBuilder(body.length());
        int i = 0;
        while (i < body.length()) {
            char c = body.charAt(i);
            if (c == '\'') {
                int end = i + 1;
                while (true) {
                    if (end >= body.length()) {
                        throw new UnsafeSqlException("Unterminated string literal", originalSql);
                    }
                    if (body.charAt(end) == '\'') {
                        if (end + 1 < body.length() && body.charAt(end + 1) == '\'') {
                            end += 2; // '' is an escaped quote inside the literal
                            continue;
                        }
                        break;
                    }
                    end++;
                }
                out.append("''");
                i = end + 1;
            } else if (c == '"') {
                int end = body.indexOf('"', i + 1);
                if (end < 0) {
                    throw new UnsafeSqlException("Unterminated quoted identifier", originalSql);
                }
                out.append(body, i, end + 1);
                i = end + 1;
            } else if (body.startsWith("--", i) || body.startsWith("/*", i)) {
                throw new UnsafeSqlException("SQL comments are not allowed", originalSql);
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    static List<String> tokenize(String masked) {
        List<String> tokens = new ArrayList<>();
        Matcher m = TOKEN.matcher(masked);
        while (m.find()) {
            tokens.add(m.group());
        }
        return tokens;
    }

    /** Names defined by WITH name AS ( ... ), which may be used like tables. */
    private static Set<String> findCteNames(List<String> tokens) {
        Set<String> names = new LinkedHashSet<>();
        for (int i = 0; i + 2 < tokens.size(); i++) {
            if (isIdentifier(tokens.get(i))
                    && tokens.get(i + 1).equalsIgnoreCase("AS")
                    && tokens.get(i + 2).equals("(")) {
                names.add(normalize(tokens.get(i)));
            }
        }
        return names;
    }

    /** Lower-cased table names that follow FROM or JOIN, including FROM a, b lists. */
    private static Set<String> findTableReferences(List<String> tokens, String originalSql) {
        Set<String> tables = new LinkedHashSet<>();
        Deque<String> openParens = new ArrayDeque<>(); // the token before each open "("
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            String upper = token.toUpperCase(Locale.ROOT);
            if (token.equals("(")) {
                openParens.push(i > 0 ? tokens.get(i - 1).toUpperCase(Locale.ROOT) : "");
            } else if (token.equals(")")) {
                openParens.poll();
            } else if (upper.equals("JOIN")) {
                readTableName(tokens, i + 1, tables, originalSql);
            } else if (upper.equals("FROM")
                    && !FROM_IN_ARGUMENT_FUNCTIONS.contains(openParens.isEmpty() ? "" : openParens.peek())) {
                int next = readTableName(tokens, i + 1, tables, originalSql);
                // FROM a [alias], b [alias], ...
                while (next < tokens.size()) {
                    next = skipAlias(tokens, next);
                    if (next < tokens.size() && tokens.get(next).equals(",")) {
                        next = readTableName(tokens, next + 1, tables, originalSql);
                    } else {
                        break;
                    }
                }
            }
        }
        return tables;
    }

    /** Reads one table name at {@code pos}; a "(" means a subquery, checked on its own FROM. */
    private static int readTableName(List<String> tokens, int pos, Set<String> tables, String originalSql) {
        if (pos >= tokens.size() || tokens.get(pos).equals("(")) {
            return pos;
        }
        if (pos + 1 < tokens.size() && tokens.get(pos + 1).equals(".")) {
            throw new UnsafeSqlException("Schema-qualified table names are not allowed", originalSql);
        }
        tables.add(normalize(tokens.get(pos)));
        return pos + 1;
    }

    private static int skipAlias(List<String> tokens, int pos) {
        if (pos < tokens.size() && tokens.get(pos).equalsIgnoreCase("AS")) {
            pos++;
        }
        if (pos < tokens.size() && isIdentifier(tokens.get(pos))
                && !CLAUSE_KEYWORDS.contains(tokens.get(pos).toUpperCase(Locale.ROOT))) {
            pos++;
        }
        return pos;
    }

    private static boolean isIdentifier(String token) {
        return Character.isLetter(token.charAt(0)) || token.charAt(0) == '_' || token.charAt(0) == '"';
    }

    private static String normalize(String identifier) {
        return identifier.replace("\"", "").toLowerCase(Locale.ROOT);
    }
}
