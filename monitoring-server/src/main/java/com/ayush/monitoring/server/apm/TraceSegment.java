package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.ingest.MetricsBatch;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One row of a trace's waterfall: a database or outgoing HTTP call, or identical calls in a row.
 *
 * @param kind         DB or HTTP
 * @param name         the SQL, or the HTTP method and URL
 * @param queryId      the query's id on the queries page, or null for HTTP calls and deleted queries
 * @param leftPercent  where its bar starts, as a share of the transaction's time
 * @param widthPercent how long its bar is, as a share of the transaction's time
 */
public record TraceSegment(String kind, String name, Long queryId, double offsetMs, double durationMs, long count,
                           long errors, double leftPercent, double widthPercent) {

    /** "GET https://host/path", as the agent names HTTP calls. */
    private static final Pattern HTTP_CALL = Pattern.compile("(\\S+) (?:[a-z]+://)?([^/]*)(/.*)?");

    public boolean http() {
        return MetricsBatch.Segment.HTTP.equals(kind);
    }

    /** SELECT and so on for a query, the method for an HTTP call. */
    public String verb() {
        if (!http()) {
            return QuerySummary.verbOf(name);
        }
        Matcher call = HTTP_CALL.matcher(name);
        return call.matches() ? call.group(1) : "HTTP";
    }

    /** The main table of a query, or the host of an HTTP call. */
    public String target() {
        if (!http()) {
            return QuerySummary.targetOf(name);
        }
        Matcher call = HTTP_CALL.matcher(name);
        return call.matches() ? call.group(2) : name;
    }

    /** The full SQL, or the URL's path. */
    public String detail() {
        if (!http()) {
            return name;
        }
        Matcher call = HTTP_CALL.matcher(name);
        return call.matches() && call.group(3) != null ? call.group(3) : "/";
    }

    /** Repeated calls, as in an N+1 loop. */
    public boolean repeated() {
        return count > 1;
    }
}
