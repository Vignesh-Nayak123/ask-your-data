package com.askdata.exception;

/**
 * Base class for the errors this service reports to callers.
 * Carries the SQL involved (if any) so the error response can show it.
 */
public abstract class AskDataException extends RuntimeException {

    private final String sql;

    protected AskDataException(String message, String sql, Throwable cause) {
        super(message, cause);
        this.sql = sql;
    }

    public String getSql() {
        return sql;
    }
}
