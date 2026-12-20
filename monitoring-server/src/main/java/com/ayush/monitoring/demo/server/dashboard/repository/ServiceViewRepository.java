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

    private static final String VISIBLE_SERVICES = """
            SELECT s.id, s.name, n.name AS namespace, s.created_at, un.role
            FROM services s
            JOIN namespaces n ON n.id = s.namespace_id
            JOIN user_namespaces un ON un.namespace_id = s.namespace_id
            JOIN users u ON u.id = un.user_id
            WHERE u.email = ?
            """;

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

    private static ServiceView map(ResultSet rs, int rowNum) throws SQLException {
        return new ServiceView(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("namespace"),
                rs.getTimestamp("created_at").toLocalDateTime(),
                rs.getString("role").equals("ADMIN"));
    }
}
