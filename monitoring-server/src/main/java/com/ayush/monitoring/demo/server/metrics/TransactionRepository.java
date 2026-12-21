package com.ayush.monitoring.demo.server.metrics;

import com.ayush.monitoring.demo.server.utils.CryptoUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Transactions kept whole by agents, with the database calls they made. */
@Repository
@RequiredArgsConstructor
public class TransactionRepository {

    private static final TypeReference<List<MetricsBatch.Segment>> SEGMENTS = new TypeReference<>() {};

    /** Bars shorter than this are still visible. */
    private static final double MIN_BAR_PERCENT = 0.4;

    /** An agent may resend a batch after a timeout, so a row that already exists is left alone. */
    private static final String INSERT = """
            INSERT INTO transaction_traces
                (service_id, trace_id, instance, window_start, method, route, status, duration_micros,
                 db_calls, db_micros, external_calls, external_micros,
                 error_fingerprint, error_type, error_message, segments, truncated)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE id = id
            """;

    private static final String SUMMARY_COLUMNS = """
            trace_id, method, route, window_start, duration_micros, status, db_calls, db_micros,
            external_calls, external_micros, error_type
            """;

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public void save(long serviceId, MetricsBatch batch) {
        List<Object[]> rows = new ArrayList<>();
        for (MetricsBatch.Transaction t : batch.transactions()) {
            MetricsBatch.TraceError error = t.error();
            rows.add(new Object[]{
                    serviceId, t.id(), batch.instance(), t.start(), t.method(), t.route(), t.status(),
                    t.durationMicros(), t.dbCalls(), t.dbMicros(), t.externalCalls(), t.externalMicros(),
                    error == null ? null : error.fingerprint(),
                    error == null ? null : error.type(),
                    error == null ? null : error.message(),
                    json.writeValueAsString(t.segments()),
                    t.truncated()});
        }
        jdbc.batchUpdate(INSERT, rows);
    }

    /** The slowest traces of one transaction, failed ones included. */
    public List<TraceSummary> findSlowest(long serviceId, String method, String route, TimeRange range, int limit) {
        return jdbc.query("""
                SELECT %s
                FROM transaction_traces
                WHERE service_id = ? AND method = ? AND route = ? AND window_start >= ? AND window_start < ?
                ORDER BY duration_micros DESC
                LIMIT ?
                """.formatted(SUMMARY_COLUMNS), SUMMARY,
                serviceId, method, route, range.from(), range.to(), limit);
    }

    /** The latest traces that ended with an error, newest first. */
    public List<TraceSummary> findWithError(long serviceId, String fingerprint, TimeRange range, int limit) {
        return jdbc.query("""
                SELECT %s
                FROM transaction_traces
                WHERE service_id = ? AND error_fingerprint = ? AND window_start >= ? AND window_start < ?
                ORDER BY window_start DESC
                LIMIT ?
                """.formatted(SUMMARY_COLUMNS), SUMMARY,
                serviceId, fingerprint, range.from(), range.to(), limit);
    }

    public Optional<TraceDetails> find(long serviceId, String traceId) {
        return jdbc.query("""
                SELECT t.*, e.id AS error_id, e.stack_trace AS error_stack_trace
                FROM transaction_traces t
                LEFT JOIN errors e ON e.service_id = t.service_id AND e.fingerprint = t.error_fingerprint
                WHERE t.service_id = ? AND t.trace_id = ?
                """, (rs, rowNum) -> {
                    long durationMicros = rs.getLong("duration_micros");
                    List<MetricsBatch.Segment> segments = json.readValue(rs.getString("segments"), SEGMENTS);
                    long errorId = rs.getLong("error_id");
                    boolean hasErrorPage = !rs.wasNull();
                    return new TraceDetails(
                            rs.getString("trace_id"),
                            rs.getString("method"),
                            rs.getString("route"),
                            toLocal(rs.getLong("window_start")),
                            durationMicros / 1_000.0,
                            rs.getInt("status"),
                            rs.getLong("db_calls"),
                            rs.getLong("db_micros") / 1_000.0,
                            rs.getLong("external_calls"),
                            rs.getLong("external_micros") / 1_000.0,
                            hasErrorPage ? errorId : null,
                            rs.getString("error_type"),
                            rs.getString("error_message"),
                            rs.getString("error_stack_trace"),
                            rs.getBoolean("truncated"),
                            toRows(serviceId, durationMicros, segments));
                }, serviceId, traceId).stream().findFirst();
    }

    private List<TraceSegment> toRows(long serviceId, long durationMicros, List<MetricsBatch.Segment> segments) {
        // A query can end after the transaction if it ran on, such as a cancelled one.
        long total = Math.max(1, segments.stream().mapToLong(MetricsBatch.Segment::endMicros)
                .reduce(durationMicros, Math::max));
        Map<String, Long> queryIds = findQueryIds(serviceId, segments);
        return segments.stream().map(s -> {
            double left = 100.0 * s.offsetMicros() / total;
            double width = Math.max(MIN_BAR_PERCENT, 100.0 * (s.endMicros() - s.offsetMicros()) / total);
            Long queryId = MetricsBatch.Segment.DB.equals(s.kind()) ? queryIds.get(s.name()) : null;
            return new TraceSegment(s.kind(), s.name(), queryId, s.offsetMicros() / 1_000.0,
                    s.durationMicros() / 1_000.0, s.count(), s.errors(),
                    Math.min(left, 100 - MIN_BAR_PERCENT), Math.min(width, 100 - left));
        }).toList();
    }

    /** The ids of these queries on the queries page, by SQL. */
    private Map<String, Long> findQueryIds(long serviceId, List<MetricsBatch.Segment> segments) {
        Map<String, String> sqlByHash = new HashMap<>();
        Set<String> sqls = new LinkedHashSet<>();
        segments.stream().filter(s -> MetricsBatch.Segment.DB.equals(s.kind())).forEach(s -> sqls.add(s.name()));
        sqls.forEach(sql -> sqlByHash.put(CryptoUtils.sha256(sql), sql));
        if (sqlByHash.isEmpty()) {
            return Map.of();
        }
        List<Object> params = new ArrayList<>();
        params.add(serviceId);
        params.addAll(sqlByHash.keySet());
        Map<String, Long> ids = new HashMap<>();
        jdbc.query("SELECT id, sql_hash FROM queries WHERE service_id = ? AND sql_hash IN (%s)"
                        .formatted(String.join(",", Collections.nCopies(sqlByHash.size(), "?"))),
                rs -> {
                    ids.put(sqlByHash.get(rs.getString("sql_hash")), rs.getLong("id"));
                }, params.toArray());
        return ids;
    }

    private static final RowMapper<TraceSummary> SUMMARY = (rs, rowNum) -> new TraceSummary(
            rs.getString("trace_id"),
            rs.getString("method"),
            rs.getString("route"),
            toLocal(rs.getLong("window_start")),
            rs.getLong("duration_micros") / 1_000.0,
            rs.getInt("status"),
            rs.getLong("db_calls"),
            rs.getLong("db_micros") / 1_000.0,
            rs.getLong("external_calls"),
            rs.getLong("external_micros") / 1_000.0,
            rs.getString("error_type"));

    private static LocalDateTime toLocal(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault());
    }
}
