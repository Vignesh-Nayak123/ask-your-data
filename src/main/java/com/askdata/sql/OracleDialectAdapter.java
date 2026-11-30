package com.askdata.sql;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Rewrites the SQLite-style SQL the model was trained on (Spider) into Oracle SQL.
 *
 * <p>What it handles:
 * <ul>
 *   <li>trailing semicolons are removed (Oracle JDBC rejects them)</li>
 *   <li>{@code LIMIT n} becomes {@code FETCH FIRST n ROWS ONLY}</li>
 *   <li>{@code LIMIT n OFFSET m} and {@code LIMIT m, n} become
 *       {@code OFFSET m ROWS FETCH NEXT n ROWS ONLY}</li>
 *   <li>{@code FROM customers AS c} / {@code JOIN orders AS o}: Oracle does not allow
 *       AS before a table alias, so the AS is dropped</li>
 *   <li>double quotes: SQLite accepts {@code "France"} as a string. If the quoted word is
 *       a known table or column it becomes a plain identifier, otherwise it becomes the
 *       string literal {@code 'France'}</li>
 *   <li>{@code IFNULL(} becomes {@code NVL(}</li>
 * </ul>
 *
 * <p>What it does NOT handle (the query then fails in Oracle and is reported as
 * EXECUTION_FAILED): SQLite date functions such as {@code strftime} or {@code date('now')},
 * {@code LIKE} being case-insensitive in SQLite but case-sensitive in Oracle,
 * SQLite's loose GROUP BY (selecting columns that are not grouped), and type names
 * like {@code CAST(x AS TEXT)}.
 *
 * <p>Single-quoted string literals are never changed.
 */
@Component
public class OracleDialectAdapter {

    private static final Pattern LIMIT_COMMA = Pattern.compile("(?i)\\bLIMIT\\s+(\\d+)\\s*,\\s*(\\d+)");
    private static final Pattern LIMIT_OFFSET = Pattern.compile("(?i)\\bLIMIT\\s+(\\d+)\\s+OFFSET\\s+(\\d+)");
    private static final Pattern LIMIT = Pattern.compile("(?i)\\bLIMIT\\s+(\\d+)");
    private static final Pattern TABLE_ALIAS_AS =
            Pattern.compile("(?i)(\\bFROM|\\bJOIN|,)(\\s*)([A-Za-z_]\\w*)\\s+AS\\s+([A-Za-z_]\\w*)");
    private static final Pattern IFNULL = Pattern.compile("(?i)\\bIFNULL\\s*\\(");

    /** Stand-in for a string literal while the regexes run; cannot appear in real SQL. */
    private static final char LITERAL_MARK = '\u0000';

    /**
     * @param sql              SQL as produced by the model
     * @param knownIdentifiers lower-case table and column names of the schema
     * @return SQL that Oracle accepts, as far as the rules above go
     */
    public String adapt(String sql, Set<String> knownIdentifiers) {
        if (sql == null) {
            return null;
        }
        String trimmed = sql.trim();
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }

        // 1. Pull out string literals so the regexes below can never touch them.
        List<String> literals = new ArrayList<>();
        String code = extractLiterals(trimmed, knownIdentifiers, literals);

        // 2. Rewrite the code. Order matters: the two-number LIMIT forms go first.
        code = LIMIT_COMMA.matcher(code).replaceAll("OFFSET $1 ROWS FETCH NEXT $2 ROWS ONLY");
        code = LIMIT_OFFSET.matcher(code).replaceAll("OFFSET $2 ROWS FETCH NEXT $1 ROWS ONLY");
        code = LIMIT.matcher(code).replaceAll("FETCH FIRST $1 ROWS ONLY");
        code = TABLE_ALIAS_AS.matcher(code).replaceAll("$1$2$3 $4");
        code = IFNULL.matcher(code).replaceAll("NVL(");

        // 3. Put the literals back.
        return restoreLiterals(code, literals);
    }

    /**
     * Copies {@code sql} with every string literal replaced by a marker, collecting the
     * literals (in Oracle single-quote form) into {@code literals}.
     */
    private static String extractLiterals(String sql, Set<String> knownIdentifiers, List<String> literals) {
        StringBuilder code = new StringBuilder(sql.length());
        int i = 0;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (c == '\'') {
                int end = endOfSingleQuoted(sql, i);
                literals.add(sql.substring(i, end));
                code.append(LITERAL_MARK);
                i = end;
            } else if (c == '"') {
                int close = sql.indexOf('"', i + 1);
                if (close < 0) { // unbalanced: leave it for the validator to reject
                    code.append(sql.substring(i));
                    break;
                }
                String word = sql.substring(i + 1, close);
                if (knownIdentifiers.contains(word.toLowerCase(Locale.ROOT))) {
                    code.append(word.toLowerCase(Locale.ROOT));
                } else {
                    literals.add("'" + word.replace("'", "''") + "'");
                    code.append(LITERAL_MARK);
                }
                i = close + 1;
            } else {
                code.append(c);
                i++;
            }
        }
        return code.toString();
    }

    /** Index just past the closing quote of the literal that starts at {@code start}. */
    private static int endOfSingleQuoted(String sql, int start) {
        int i = start + 1;
        while (i < sql.length()) {
            if (sql.charAt(i) == '\'') {
                if (i + 1 < sql.length() && sql.charAt(i + 1) == '\'') {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return sql.length(); // unterminated: the validator rejects it later
    }

    private static String restoreLiterals(String code, List<String> literals) {
        StringBuilder out = new StringBuilder(code.length());
        int next = 0;
        for (char c : code.toCharArray()) {
            if (c == LITERAL_MARK) {
                out.append(literals.get(next++));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
