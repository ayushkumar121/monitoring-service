package com.ayush.monitoring.server.service;

import com.ayush.monitoring.server.logs.LogLevel;
import com.ayush.monitoring.server.web.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * The services table. Queries for the dashboard are limited to the namespaces the given user belongs to;
 * the ones for agents to the namespace of their API key.
 */
@Repository
@RequiredArgsConstructor
public class ServiceRepository {

    /**
     * Agents send metrics every 10 seconds, so a minute without any data means the agent has stopped,
     * or can't reach the server.
     */
    private static final String ACTIVE = "COALESCE(s.last_seen_at >= CURRENT_TIMESTAMP - INTERVAL 1 MINUTE, FALSE)";

    private static final String VISIBLE_SERVICES = """
            SELECT s.id, s.name, n.name AS namespace, s.created_at, s.last_seen_at, %s AS active, un.role
            FROM services s
            JOIN namespaces n ON n.id = s.namespace_id
            JOIN user_namespaces un ON un.namespace_id = s.namespace_id
            JOIN users u ON u.id = un.user_id
            WHERE u.email = ?
            """.formatted(ACTIVE);

    private final JdbcClient jdbc;

    /** What saving an agent's batch needs. */
    public record Ingesting(long id, LogLevel logLevel) {}

    // For the dashboard

    public List<ServiceView> findAllForUser(String email) {
        return jdbc.sql(VISIBLE_SERVICES + " ORDER BY n.name, s.name")
                .param(email)
                .query(ServiceRepository::map)
                .list();
    }

    /** The service, or 404 if it doesn't exist or isn't in one of the user's namespaces. */
    public ServiceView getForUser(String email, long serviceId) {
        return jdbc.sql(VISIBLE_SERVICES + " AND s.id = ?")
                .param(email)
                .param(serviceId)
                .query(ServiceRepository::map)
                .optional()
                .orElseThrow(NotFoundException::new);
    }

    /**
     * Deletes a service and all its data, if the user is an admin of its namespace and its agent has
     * stopped. Otherwise the agent's next batch would add it again. Returns false if nothing was deleted.
     */
    public boolean delete(String email, long serviceId) {
        return jdbc.sql("""
                DELETE FROM services s
                WHERE s.id = ?
                  AND NOT %s
                  AND s.namespace_id IN (
                      SELECT un.namespace_id FROM user_namespaces un
                      JOIN users u ON u.id = un.user_id
                      WHERE u.email = ? AND un.role = 'ADMIN')
                """.formatted(ACTIVE))
                .param(serviceId)
                .param(email)
                .update() == 1;
    }

    public Retention findRetention(long serviceId) {
        return jdbc.sql("SELECT apm_days, traffic_days, log_days FROM services WHERE id = ?")
                .param(serviceId)
                .query((rs, rowNum) -> new Retention(rs.getInt("apm_days"), rs.getInt("traffic_days"), rs.getInt("log_days")))
                .single();
    }

    public LogLevel findLogLevel(long serviceId) {
        return LogLevel.valueOf(jdbc.sql("SELECT log_level FROM services WHERE id = ?")
                .param(serviceId)
                .query(String.class)
                .single());
    }

    /** Returns false if the user is not an admin of the service's namespace. */
    public boolean updateSettings(String email, long serviceId, Retention retention, LogLevel logLevel) {
        return jdbc.sql("""
                UPDATE services s
                JOIN user_namespaces un ON un.namespace_id = s.namespace_id
                JOIN users u ON u.id = un.user_id
                SET s.apm_days = ?, s.traffic_days = ?, s.log_days = ?, s.log_level = ?
                WHERE s.id = ? AND u.email = ? AND un.role = 'ADMIN'
                """)
                .param(retention.apmDays())
                .param(retention.trafficDays())
                .param(retention.logDays())
                .param(logLevel.name())
                .param(serviceId)
                .param(email)
                .update() == 1;
    }

    // For agents

    /** The service with this name, added if this is its first batch. */
    public Ingesting findOrCreate(long namespaceId, String name) {
        Optional<Ingesting> found = findForIngest(namespaceId, name);
        if (found.isPresent()) {
            return found.get();
        }
        jdbc.sql("INSERT INTO services (namespace_id, name) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = id")
                .param(namespaceId)
                .param(name)
                .update();
        return findForIngest(namespaceId, name).orElseThrow();
    }

    /** At most every 15 seconds, since logs alone arrive every second. */
    public void markSeen(long serviceId) {
        jdbc.sql("""
                UPDATE services SET last_seen_at = CURRENT_TIMESTAMP
                WHERE id = ? AND (last_seen_at IS NULL OR last_seen_at < CURRENT_TIMESTAMP - INTERVAL 15 SECOND)
                """)
                .param(serviceId)
                .update();
    }

    private Optional<Ingesting> findForIngest(long namespaceId, String name) {
        return jdbc.sql("SELECT id, log_level FROM services WHERE namespace_id = ? AND name = ?")
                .param(namespaceId)
                .param(name)
                .query((rs, rowNum) -> new Ingesting(rs.getLong("id"), LogLevel.valueOf(rs.getString("log_level"))))
                .optional();
    }

    private static ServiceView map(ResultSet rs, int rowNum) throws SQLException {
        return new ServiceView(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("namespace"),
                rs.getTimestamp("created_at").toLocalDateTime(),
                rs.getTimestamp("last_seen_at") == null ? null : rs.getTimestamp("last_seen_at").toLocalDateTime(),
                rs.getBoolean("active"),
                rs.getString("role").equals("ADMIN"));
    }
}
