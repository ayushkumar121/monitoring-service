package com.ayush.monitoring.demo.server.retention;

import com.ayush.monitoring.demo.server.logs.LogLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class RetentionRepository {

    private static final int DELETE_LIMIT = 10_000;

    private final JdbcTemplate jdbc;

    public Retention find(long serviceId) {
        return jdbc.queryForObject("SELECT apm_days, traffic_days, log_days FROM services WHERE id = ?",
                (rs, rowNum) -> new Retention(rs.getInt("apm_days"), rs.getInt("traffic_days"), rs.getInt("log_days")),
                serviceId);
    }

    public LogLevel findLogLevel(long serviceId) {
        return LogLevel.valueOf(jdbc.queryForObject("SELECT log_level FROM services WHERE id = ?", String.class, serviceId));
    }

    /** Returns false if the user is not an admin of the service's namespace. */
    public boolean update(String email, long serviceId, Retention retention, LogLevel logLevel) {
        return jdbc.update("""
                UPDATE services s
                JOIN user_namespaces un ON un.namespace_id = s.namespace_id
                JOIN users u ON u.id = un.user_id
                SET s.apm_days = ?, s.traffic_days = ?, s.log_days = ?, s.log_level = ?
                WHERE s.id = ? AND u.email = ? AND un.role = 'ADMIN'
                """, retention.apmDays(), retention.trafficDays(), retention.logDays(), logLevel.name(), serviceId, email) == 1;
    }

    List<Long> findServiceIds() {
        return jdbc.queryForList("SELECT id FROM services", Long.class);
    }

    void deleteApmBefore(long serviceId, long epochMs) {
        deleteRows("endpoint_metrics", "service_id", serviceId, epochMs);
        deleteRows("jvm_metrics", "service_id", serviceId, epochMs);
        deleteRows("transaction_traces", "service_id", serviceId, epochMs);
        // Queries and errors are stored once, with their counts in another table.
        Map.of("queries", "query", "errors", "error").forEach((table, name) -> {
            String metrics = name + "_metrics";
            String column = name + "_id";
            for (long id : jdbc.queryForList("SELECT id FROM " + table + " WHERE service_id = ?", Long.class, serviceId)) {
                deleteRows(metrics, column, id, epochMs);
            }
            jdbc.update("DELETE FROM %1$s WHERE service_id = ? AND NOT EXISTS (SELECT 1 FROM %2$s m WHERE m.%3$s = %1$s.id)"
                    .formatted(table, metrics, column), serviceId);
        });
    }

    void deleteTrafficBefore(long serviceId, long epochMs) {
        for (String table : List.of("traffic_ips", "traffic_clients", "traffic_referrers")) {
            deleteRows(table, "service_id", serviceId, epochMs);
        }
    }

    void deleteLogsBefore(long serviceId, long epochMs) {
        deleteRows("logs", "service_id", serviceId, epochMs);
    }

    /** In small steps, so that agents can keep saving meanwhile. */
    private void deleteRows(String table, String column, long id, long epochMs) {
        String sql = "DELETE FROM %s WHERE %s = ? AND window_start < ? ORDER BY window_start LIMIT ?".formatted(table, column);
        int deleted;
        do {
            deleted = jdbc.update(sql, id, epochMs, DELETE_LIMIT);
        } while (deleted == DELETE_LIMIT);
    }
}
