package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.web.TimeRange;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.util.List;

/** One point on the endpoint and query charts. Durations and errors are null when there were no requests. */
public record LatencyPoint(long startMs, long requests, double perMinute,
                           Double avgMs, Double p95Ms, Double errorPercent) {

    static LatencyPoint empty(long startMs) {
        return new LatencyPoint(startMs, 0, 0, null, null, null);
    }

    /** Puts rows with step, requests, errors, total_micros, max_micros and buckets into their points. */
    static RowCallbackHandler fillInto(List<LatencyPoint> points, TimeRange range) {
        return rs -> {
            int step = rs.getInt("step");
            long requests = rs.getLong("requests");
            points.set(step, new LatencyPoint(
                    points.get(step).startMs(),
                    requests,
                    requests / range.minutesInStep(step),
                    rs.getLong("total_micros") / 1_000.0 / requests,
                    LatencyBuckets.p95Ms(rs),
                    100.0 * rs.getLong("errors") / requests));
        };
    }
}
