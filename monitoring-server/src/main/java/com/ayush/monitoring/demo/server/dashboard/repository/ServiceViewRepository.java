package com.ayush.monitoring.demo.server.dashboard.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Every query here is limited to the namespaces the given user belongs to. */
@Repository
@RequiredArgsConstructor
public class ServiceViewRepository {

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

    public List<ServiceView> findAllForUser(String email) {
        return jdbc.sql(VISIBLE_SERVICES + " ORDER BY n.name, s.name")
                .param(email)
                .query(ServiceViewRepository::map)
                .list();
    }

    public Optional<ServiceView> findForUser(String email, long serviceId) {
        return jdbc.sql(VISIBLE_SERVICES + " AND s.id = ?")
                .param(email)
                .param(serviceId)
                .query(ServiceViewRepository::map)
                .optional();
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
