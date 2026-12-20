package com.ayush.monitoring.demo.server.metrics;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Unhandled exceptions. */
@Repository
@RequiredArgsConstructor
public class ErrorRepository {

    /** Keeps a recent message and stack trace. last_seen comes last, since the others compare with it. */
    private static final String INSERT_ERROR = """
            INSERT INTO errors (service_id, fingerprint, type, location, message, stack_trace, first_seen, last_seen)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?) AS new
            ON DUPLICATE KEY UPDATE
                message = IF(new.last_seen > errors.last_seen, new.message, errors.message),
                stack_trace = IF(new.last_seen > errors.last_seen, new.stack_trace, errors.stack_trace),
                first_seen = LEAST(errors.first_seen, new.first_seen),
                last_seen = GREATEST(errors.last_seen, new.last_seen)
            """;

    /** An agent may resend a batch after a timeout, so a row that already exists is left alone. */
    private static final String INSERT_METRICS = """
            INSERT INTO error_metrics (error_id, window_start, instance, occurrences)
            VALUES ((SELECT id FROM errors WHERE service_id = ? AND fingerprint = ?), ?, ?, ?)
            ON DUPLICATE KEY UPDATE id = id
            """;

    private final JdbcTemplate jdbc;

    @Transactional
    public void save(long serviceId, MetricsBatch batch) {
        List<Object[]> errors = new ArrayList<>();
        List<Object[]> metrics = new ArrayList<>();
        // Sorted, so that instances saving the same errors at once can't block each other.
        batch.errors().stream().sorted(Comparator.comparing(MetricsBatch.Error::fingerprint)).forEach(e -> {
            errors.add(new Object[]{serviceId, e.fingerprint(), e.type(), e.location(), e.message(),
                    e.stackTrace(), e.lastSeen(), e.lastSeen()});
            metrics.add(new Object[]{serviceId, e.fingerprint(), batch.windowStart(), batch.instance(), e.count()});
        });
        jdbc.batchUpdate(INSERT_ERROR, errors);
        jdbc.batchUpdate(INSERT_METRICS, metrics);
    }

    /** The most frequent errors first. */
    public List<ErrorSummary> findSummaries(long serviceId, TimeRange range, int limit) {
        return jdbc.query("""
                SELECT e.id, e.type, e.location, e.message, e.last_seen, SUM(m.occurrences) AS occurrences
                FROM errors e
                JOIN error_metrics m ON m.error_id = e.id
                WHERE e.service_id = ? AND m.window_start >= ? AND m.window_start < ?
                GROUP BY e.id
                ORDER BY SUM(m.occurrences) DESC, e.last_seen DESC
                LIMIT ?
                """, (rs, rowNum) -> new ErrorSummary(
                        rs.getLong("id"),
                        rs.getString("type"),
                        rs.getString("location"),
                        rs.getString("message"),
                        rs.getLong("occurrences"),
                        toLocal(rs.getLong("last_seen"))),
                serviceId, range.from(), range.to(), limit);
    }

    public Optional<ErrorDetails> find(long serviceId, long errorId) {
        return jdbc.query("SELECT * FROM errors WHERE service_id = ? AND id = ?",
                (rs, rowNum) -> new ErrorDetails(
                        rs.getLong("id"),
                        rs.getString("type"),
                        rs.getString("location"),
                        rs.getString("message"),
                        rs.getString("stack_trace"),
                        toLocal(rs.getLong("first_seen")),
                        toLocal(rs.getLong("last_seen"))),
                serviceId, errorId).stream().findFirst();
    }

    public List<ErrorPoint> findPoints(long errorId, TimeRange range) {
        List<ErrorPoint> points = range.fill(start -> new ErrorPoint(start, 0, 0));
        jdbc.query("""
                SELECT (window_start - ?) DIV ? AS step, SUM(occurrences) AS occurrences
                FROM error_metrics
                WHERE error_id = ? AND window_start >= ? AND window_start < ?
                GROUP BY step
                """, rs -> {
                    int step = rs.getInt("step");
                    long occurrences = rs.getLong("occurrences");
                    points.set(step, new ErrorPoint(points.get(step).startMs(), occurrences,
                            occurrences / range.minutesInStep(step)));
                }, range.from(), range.stepMs(), errorId, range.from(), range.to());
        return points;
    }

    private static LocalDateTime toLocal(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault());
    }
}
