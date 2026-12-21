package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.ingest.MetricsBatch;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Request metrics for each endpoint. */
@Repository
@RequiredArgsConstructor
public class EndpointRepository {

    /** An agent may resend a batch after a timeout, so a row that already exists is left alone. */
    private static final String INSERT = """
            INSERT INTO endpoint_metrics
                (service_id, window_start, instance, method, route, status,
                 requests, total_micros, max_micros, %s)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, %s)
            ON DUPLICATE KEY UPDATE id = id
            """.formatted(LatencyBuckets.COLUMNS, LatencyBuckets.PLACEHOLDERS);

    private static final String TOTALS = """
            SUM(requests) AS requests,
            SUM(CASE WHEN status >= 500 THEN requests ELSE 0 END) AS errors,
            SUM(total_micros) AS total_micros,
            MAX(max_micros) AS max_micros,
            %s
            """.formatted(LatencyBuckets.SUMS);

    private static final String SUMMARIES = """
            SELECT method, route, %s
            FROM endpoint_metrics
            WHERE service_id = ? AND window_start >= ? AND window_start < ?
            GROUP BY method, route
            ORDER BY SUM(total_micros) DESC
            LIMIT ?
            """.formatted(TOTALS);

    private static final String POINTS = """
            SELECT (window_start - ?) DIV ? AS step, %s
            FROM endpoint_metrics
            WHERE service_id = ? AND window_start >= ? AND window_start < ? AND method = ? AND route = ?
            GROUP BY step
            """.formatted(TOTALS);

    /** Requests only, since scheduled and async methods would skew response time and throughput. */
    private static final String SERVICE_TOTALS = """
            SELECT %s
            FROM endpoint_metrics
            WHERE service_id = ? AND window_start >= ? AND window_start < ? AND method <> 'JOB'
            """.formatted(TOTALS);

    private static final String SERVICE_POINTS = """
            SELECT (window_start - ?) DIV ? AS step, %s
            FROM endpoint_metrics
            WHERE service_id = ? AND window_start >= ? AND window_start < ? AND method <> 'JOB'
            GROUP BY step
            """.formatted(TOTALS);

    private static final String INSTANCE_POINTS = """
            SELECT (window_start - ?) DIV ? AS step, %s
            FROM endpoint_metrics
            WHERE service_id = ? AND window_start >= ? AND window_start < ? AND method <> 'JOB' AND instance = ?
            GROUP BY step
            """.formatted(TOTALS);

    private final JdbcTemplate jdbc;

    @Transactional
    public void save(long serviceId, MetricsBatch batch) {
        List<Object[]> rows = new ArrayList<>();
        for (MetricsBatch.Endpoint e : batch.endpoints()) {
            List<Object> row = new ArrayList<>(List.of(
                    serviceId, batch.windowStart(), batch.instance(), e.method(), e.route(), e.status(),
                    e.count(), e.totalMicros(), e.maxMicros()));
            for (long bucket : e.buckets()) {
                row.add(bucket);
            }
            rows.add(row.toArray());
        }
        jdbc.batchUpdate(INSERT, rows);
    }

    /** Transactions that used the most time, busiest first. */
    public List<EndpointSummary> findSummaries(long serviceId, TimeRange range, int limit) {
        return jdbc.query(SUMMARIES, (rs, rowNum) -> {
            long requests = rs.getLong("requests");
            return new EndpointSummary(
                    rs.getString("method"),
                    rs.getString("route"),
                    requests,
                    requests / range.totalMinutes(),
                    rs.getLong("total_micros") / 1_000.0 / requests,
                    LatencyBuckets.p95Ms(rs),
                    rs.getLong("max_micros") / 1_000.0,
                    100.0 * rs.getLong("errors") / requests);
        }, serviceId, range.from(), range.to(), limit);
    }

    /** All requests together. */
    LatencyTotals findTotals(long serviceId, TimeRange range) {
        return jdbc.queryForObject(SERVICE_TOTALS, (rs, rowNum) -> {
            long requests = rs.getLong("requests");
            return requests == 0
                    ? new LatencyTotals(0, null, null)
                    : new LatencyTotals(requests, LatencyBuckets.p95Ms(rs), 100.0 * rs.getLong("errors") / requests);
        }, serviceId, range.from(), range.to());
    }

    /** All requests together. */
    List<LatencyPoint> findPoints(long serviceId, TimeRange range) {
        List<LatencyPoint> points = range.fill(LatencyPoint::empty);
        jdbc.query(SERVICE_POINTS, LatencyPoint.fillInto(points, range),
                range.from(), range.stepMs(), serviceId, range.from(), range.to());
        return points;
    }

    /** All requests to one running copy of the service. */
    public List<LatencyPoint> findInstancePoints(long serviceId, String instance, TimeRange range) {
        List<LatencyPoint> points = range.fill(LatencyPoint::empty);
        jdbc.query(INSTANCE_POINTS, LatencyPoint.fillInto(points, range),
                range.from(), range.stepMs(), serviceId, range.from(), range.to(), instance);
        return points;
    }

    public List<LatencyPoint> findPoints(long serviceId, String method, String route, TimeRange range) {
        List<LatencyPoint> points = range.fill(LatencyPoint::empty);
        jdbc.query(POINTS, LatencyPoint.fillInto(points, range),
                range.from(), range.stepMs(), serviceId, range.from(), range.to(), method, route);
        return points;
    }
}
