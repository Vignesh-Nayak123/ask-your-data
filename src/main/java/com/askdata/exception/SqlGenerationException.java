package com.askdata.exception;

/** The model server answered, but not with usable SQL (HTTP 502). */
public class SqlGenerationException extends AskDataException {

    public SqlGenerationException(String message) {
        super(message, null, null);
    }

    public SqlGenerationException(String message, Throwable cause) {
        super(message, null, cause);
    }
}
