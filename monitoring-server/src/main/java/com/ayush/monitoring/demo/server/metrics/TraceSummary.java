package com.ayush.monitoring.demo.server.metrics;

import java.time.LocalDateTime;

/**
 * One row of a table of traces.
 *
 * @param errorType null if it didn't end with an exception
 */
public record TraceSummary(String traceId, String method, String route, LocalDateTime startedAt, double durationMs,
                           int status, long dbCalls, double dbMs, long externalCalls, double externalMs,
                           String errorType) {

    public boolean failed() {
        return status >= 500 || errorType != null;
    }

    public String shortErrorType() {
        return errorType == null ? null : errorType.substring(errorType.lastIndexOf('.') + 1);
    }
}
