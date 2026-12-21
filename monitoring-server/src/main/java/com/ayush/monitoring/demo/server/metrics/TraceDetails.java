package com.ayush.monitoring.demo.server.metrics;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One transaction kept whole, for the trace page.
 *
 * @param externalCalls outgoing HTTP calls
 *
 * @param errorId   the error's id on the errors page, or null if there is none there
 * @param errorType null if it didn't end with an exception
 * @param errorStackTrace a recent stack trace of the same error, which has the same frames, or null
 * @param truncated whether some database calls were left out of the segments
 */
public record TraceDetails(String traceId, String method, String route, LocalDateTime startedAt, double durationMs,
                           int status, long dbCalls, double dbMs, long externalCalls, double externalMs, Long errorId, String errorType,
                           String errorMessage, String errorStackTrace, boolean truncated, List<TraceSegment> segments) {

    public boolean failed() {
        return status >= 500 || errorType != null;
    }

    /** A scheduled or async method rather than a request. */
    public boolean background() {
        return "JOB".equals(method);
    }

    /** Time spent outside of database and HTTP calls. */
    public double appMs() {
        return Math.max(0, durationMs - dbMs - externalMs);
    }

    public double dbPercent() {
        return percentOfDuration(dbMs);
    }

    public double externalPercent() {
        return percentOfDuration(externalMs);
    }

    private double percentOfDuration(double ms) {
        return durationMs == 0 ? 0 : Math.min(100, 100 * ms / durationMs);
    }

    public String shortErrorType() {
        return errorType == null ? null : errorType.substring(errorType.lastIndexOf('.') + 1);
    }
}
