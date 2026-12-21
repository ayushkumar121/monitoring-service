package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.ingest.MetricsBatch;
import com.ayush.monitoring.server.support.CryptoUtils;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Metrics for each database query. */
@Repository
@RequiredArgsConstructor
public class QueryRepository {

    private static final String INSERT_QUERY = """
            INSERT INTO queries (service_id, sql_hash, sql_text) VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE id = id
            """;

    /** An agent may resend a batch after a timeout, so a row that already exists is left alone. */
    private static final String INSERT_METRICS = """
            INSERT INTO query_metrics
                (query_id, window_start, instance, requests, errors, total_micros, max_micros, %s)
            VALUES ((SELECT id FROM queries WHERE service_id = ? AND sql_hash = ?), ?, ?, ?, ?, ?, ?, %s)
            ON DUPLICATE KEY UPDATE id = id
            """.formatted(LatencyBuckets.COLUMNS, LatencyBuckets.PLACEHOLDERS);

    private static final String TOTALS = """
            SUM(m.requests) AS requests,
            SUM(m.errors) AS errors,
            SUM(m.total_micros) AS total_micros,
            MAX(m.max_micros) AS max_micros,
            %s
            """.formatted(LatencyBuckets.SUMS);

    private static final String SUMMARIES = """
            SELECT q.id, q.sql_text, t.*
            FROM queries q
            JOIN (
                SELECT m.query_id, %s
                FROM query_metrics m
                JOIN queries s ON s.id = m.query_id
                WHERE s.service_id = ? AND m.window_start >= ? AND m.window_start < ?
                GROUP BY m.query_id
                ORDER BY SUM(m.total_micros) DESC
                LIMIT ?
            ) t ON t.query_id = q.id
            ORDER BY t.total_micros DESC
            """.formatted(TOTALS);

    private static final String POINTS = """
            SELECT (m.window_start - ?) DIV ? AS step, %s
            FROM query_metrics m
            WHERE m.query_id = ? AND m.window_start >= ? AND m.window_start < ?
            GROUP BY step
            """.formatted(TOTALS);

    private final JdbcTemplate jdbc;

    @Transactional
    public void save(long serviceId, MetricsBatch batch) {
        // Sorted, so that instances saving the same queries at once can't block each other.
        Map<String, MetricsBatch.Query> byHash = new TreeMap<>();
        for (MetricsBatch.Query query : batch.queries()) {
            byHash.put(CryptoUtils.sha256(query.sql()), query);
        }

        List<Object[]> queries = new ArrayList<>();
        List<Object[]> metrics = new ArrayList<>();
        byHash.forEach((hash, q) -> {
            queries.add(new Object[]{serviceId, hash, q.sql()});
            List<Object> row = new ArrayList<>(List.of(
                    serviceId, hash, batch.windowStart(), batch.instance(),
                    q.count(), q.errors(), q.totalMicros(), q.maxMicros()));
            for (long bucket : q.buckets()) {
                row.add(bucket);
            }
            metrics.add(row.toArray());
        });
        jdbc.batchUpdate(INSERT_QUERY, queries);
        jdbc.batchUpdate(INSERT_METRICS, metrics);
    }

    /** Queries that used the most time, busiest first. */
    public List<QuerySummary> findSummaries(long serviceId, TimeRange range, int limit) {
        return jdbc.query(SUMMARIES, (rs, rowNum) -> {
            long executions = rs.getLong("requests");
            return new QuerySummary(
                    rs.getLong("id"),
                    rs.getString("sql_text"),
                    executions,
                    executions / range.totalMinutes(),
                    rs.getLong("total_micros") / 1_000.0 / executions,
                    LatencyBuckets.p95Ms(rs),
                    rs.getLong("max_micros") / 1_000.0,
                    100.0 * rs.getLong("errors") / executions);
        }, serviceId, range.from(), range.to(), limit);
    }

    public Optional<String> findSql(long serviceId, long queryId) {
        return jdbc.queryForList("SELECT sql_text FROM queries WHERE service_id = ? AND id = ?",
                String.class, serviceId, queryId).stream().findFirst();
    }

    public List<LatencyPoint> findPoints(long queryId, TimeRange range) {
        List<LatencyPoint> points = range.fill(LatencyPoint::empty);
        jdbc.query(POINTS, LatencyPoint.fillInto(points, range),
                range.from(), range.stepMs(), queryId, range.from(), range.to());
        return points;
    }
}
