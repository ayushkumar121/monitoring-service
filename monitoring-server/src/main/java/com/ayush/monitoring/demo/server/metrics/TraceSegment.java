package com.ayush.monitoring.demo.server.metrics;

/**
 * One row of a trace's waterfall: a database call, or identical calls in a row.
 *
 * @param queryId      the query's id on the queries page, or null if it has been deleted
 * @param leftPercent  where its bar starts, as a share of the transaction's time
 * @param widthPercent how long its bar is, as a share of the transaction's time
 */
public record TraceSegment(String sql, Long queryId, double offsetMs, double durationMs, long count, long errors,
                           double leftPercent, double widthPercent) {

    public String verb() {
        return QuerySummary.verbOf(sql);
    }

    public String target() {
        return QuerySummary.targetOf(sql);
    }

    /** Repeated calls, as in an N+1 loop. */
    public boolean repeated() {
        return count > 1;
    }
}
