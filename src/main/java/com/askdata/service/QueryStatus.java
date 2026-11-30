package com.askdata.service;

/** Outcome of one /ask request. Same values as the CHECK constraint on QUERY_AUDIT.STATUS. */
public enum QueryStatus {
    SUCCESS,
    /** The SQL failed the safety checks and was never run. */
    REJECTED,
    /** The model was unreachable or did not return SQL. */
    GENERATION_FAILED,
    /** Oracle returned an error (or timed out) while running the SQL. */
    EXECUTION_FAILED
}
