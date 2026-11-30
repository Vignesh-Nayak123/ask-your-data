package com.askdata.api.dto;

/**
 * Output of QUERY_AUDIT_PKG.GET_STATS.
 *
 * @param successRate      percentage of all requests that returned rows (0-100)
 * @param avgLatencyMs     average latency of successful requests
 */
public record StatsResponse(
        long total,
        long success,
        long rejected,
        long failed,
        double successRate,
        long avgLatencyMs) {
}
