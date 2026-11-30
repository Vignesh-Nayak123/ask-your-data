package com.askdata.api.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

/** JSON body for every error this API returns. {@code sql} is left out when there is none. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String sql,
        String path) {
}
