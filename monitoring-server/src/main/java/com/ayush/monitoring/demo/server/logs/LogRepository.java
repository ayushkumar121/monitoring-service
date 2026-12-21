package com.ayush.monitoring.demo.server.logs;

import com.ayush.monitoring.demo.server.metrics.MetricsBatch;
import com.ayush.monitoring.demo.server.metrics.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class LogRepository {

    private static final String FIELDS = "id, logged_at, level, logger, thread, endpoint";

    /** How many a saved line has. */
    private static final int COLUMNS = 11;

    private final JdbcTemplate jdbc;

    /** An agent may resend a batch after a timeout, so a row that already exists is left alone. */
    @Transactional
    public void save(long serviceId, MetricsBatch batch, LogLevel level) {
        List<Object> params = new ArrayList<>();
        for (int i = 0; i < batch.logs().size(); i++) {
            MetricsBatch.Log log = batch.logs().get(i);
            // The agent only hears about a new level after it has sent a batch.
            if (level.includes(log.level())) {
                Collections.addAll(params, serviceId, batch.windowStart(), batch.instance(), i, log.time(), log.level().name(),
                        log.logger(), log.thread(), log.endpoint(), log.message(), log.stackTrace());
            }
        }
        if (params.isEmpty()) {
            return;
        }
        // One statement for all of them, since there can be many and one at a time is much slower.
        String row = "(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        jdbc.update("""
                INSERT INTO logs (service_id, window_start, instance, line, logged_at, level,
                                  logger, thread, endpoint, message, stack_trace)
                VALUES %s
                ON DUPLICATE KEY UPDATE id = id
                """.formatted(String.join(", ", Collections.nCopies(params.size() / COLUMNS, row))), params.toArray());
    }

    /** Newest first, with only the start of long messages. */
    public List<LogLine> find(long serviceId, TimeRange range, LogFilter filter, int limit) {
        List<Object> params = new ArrayList<>();
        String sql = "SELECT " + FIELDS + ", LEFT(message, 500) AS message, NULL AS stack_trace"
                + where(serviceId, range, filter, params) + " ORDER BY logged_at DESC, id DESC LIMIT ?";
        params.add(limit);
        return jdbc.query(sql, LogRepository::map, params.toArray());
    }

    public Optional<LogLine> find(long serviceId, long id) {
        return jdbc.query("SELECT " + FIELDS + ", message, stack_trace FROM logs WHERE service_id = ? AND id = ?",
                LogRepository::map, serviceId, id).stream().findFirst();
    }

    /** All of them, newest first. One at a time, so that they don't have to fit in memory. */
    public void forEach(long serviceId, TimeRange range, LogFilter filter, Consumer<LogLine> action) {
        List<Object> params = new ArrayList<>();
        String sql = "SELECT " + FIELDS + ", message, stack_trace"
                + where(serviceId, range, filter, params) + " ORDER BY logged_at DESC, id DESC";
        jdbc.query(connection -> {
            PreparedStatement statement =
                    connection.prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
            statement.setFetchSize(Integer.MIN_VALUE); // How to ask MySQL's driver for one row at a time.
            for (int i = 0; i < params.size(); i++) {
                statement.setObject(i + 1, params.get(i));
            }
            return statement;
        }, rs -> {
            action.accept(map(rs, 0));
        });
    }

    private static String where(long serviceId, TimeRange range, LogFilter filter, List<Object> params) {
        params.addAll(List.of(serviceId, range.from(), range.to()));
        StringBuilder sql = new StringBuilder(" FROM logs WHERE service_id = ? AND logged_at >= ? AND logged_at < ?");
        if (filter.level() != LogLevel.DEBUG) {
            List<String> levels = filter.level().lines();
            sql.append(" AND level IN (").append(String.join(", ", levels.stream().map(level -> "?").toList())).append(")");
            params.addAll(levels);
        }
        if (!filter.text().isEmpty()) {
            List<String> columns = List.of("message", "logger", "thread", "endpoint", "stack_trace");
            sql.append(columns.stream().map("LOCATE(?, %s)"::formatted).collect(Collectors.joining(" OR ", " AND (", ")")));
            columns.forEach(column -> params.add(filter.text()));
        }
        if (filter.before() != null) {
            sql.append(" AND logged_at <= ? AND (logged_at < ? OR id < ?)");
            params.addAll(List.of(filter.before().loggedAt(), filter.before().loggedAt(), filter.before().id()));
        }
        return sql.toString();
    }

    private static LogLine map(ResultSet rs, int rowNum) throws SQLException {
        return new LogLine(
                rs.getLong("id"),
                rs.getLong("logged_at"),
                rs.getString("level"),
                rs.getString("logger"),
                rs.getString("thread"),
                rs.getString("endpoint"),
                rs.getString("message"),
                rs.getString("stack_trace"));
    }
}
