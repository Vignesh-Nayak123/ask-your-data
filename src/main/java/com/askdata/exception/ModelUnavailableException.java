package com.askdata.exception;

/** The model server is down, unreachable, or still loading (HTTP 503). */
public class ModelUnavailableException extends AskDataException {

    public ModelUnavailableException(String message, Throwable cause) {
        super(message, null, cause);
    }
}
