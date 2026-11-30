package com.askdata.exception;

/** The generated SQL failed the safety checks and was not run (HTTP 422). */
public class UnsafeSqlException extends AskDataException {

    public UnsafeSqlException(String message, String sql) {
        super(message, sql, null);
    }
}
