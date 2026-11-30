package com.askdata.exception;

/** The SQL passed the checks but Oracle rejected it or it timed out (HTTP 422). */
public class QueryExecutionException extends AskDataException {

    public QueryExecutionException(String message, String sql, Throwable cause) {
        super(message, sql, cause);
    }
}
