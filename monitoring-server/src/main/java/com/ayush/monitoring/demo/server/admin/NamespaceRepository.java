package com.ayush.monitoring.demo.server.admin;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Only for the service account, since nothing here is limited to a user's own namespaces. */
@Repository
@RequiredArgsConstructor
public class NamespaceRepository {

    private static final String SUMMARIES = """
            SELECT n.id, n.name,
                   (SELECT COUNT(*) FROM services s WHERE s.namespace_id = n.id) AS services,
                   (SELECT COUNT(*) FROM user_namespaces un WHERE un.namespace_id = n.id) AS members
            FROM namespaces n
            """;

    private final JdbcTemplate jdbc;

    public List<NamespaceSummary> findAll() {
        return jdbc.query(SUMMARIES + " ORDER BY n.name", (rs, rowNum) -> new NamespaceSummary(
                rs.getLong("id"), rs.getString("name"), rs.getLong("services"), rs.getLong("members")));
    }

    public Optional<NamespaceSummary> find(long id) {
        return jdbc.query(SUMMARIES + " WHERE n.id = ?", (rs, rowNum) -> new NamespaceSummary(
                rs.getLong("id"), rs.getString("name"), rs.getLong("services"), rs.getLong("members")), id)
                .stream().findFirst();
    }

    /** Returns false if the name is already taken. */
    public boolean create(String name) {
        return jdbc.update("INSERT IGNORE INTO namespaces (name) VALUES (?)", name) == 1;
    }

    /** Also deletes its API keys. Returns false if it still has services, or doesn't exist. */
    @Transactional
    public boolean delete(long id) {
        // Locked, so that an agent can't register a service meanwhile.
        List<Long> found = jdbc.queryForList("SELECT id FROM namespaces WHERE id = ? FOR UPDATE", Long.class, id);
        Long services = jdbc.queryForObject("SELECT COUNT(*) FROM services WHERE namespace_id = ?", Long.class, id);
        if (found.isEmpty() || services > 0) {
            return false;
        }
        jdbc.update("DELETE FROM api_keys WHERE namespace_id = ?", id);
        return jdbc.update("DELETE FROM namespaces WHERE id = ?", id) == 1;
    }

    public List<MemberView> findMembers(long id) {
        return jdbc.query("""
                SELECT u.id, u.name, u.email, un.role
                FROM user_namespaces un
                JOIN users u ON u.id = un.user_id
                WHERE un.namespace_id = ?
                ORDER BY u.name, u.id
                """, (rs, rowNum) -> new MemberView(
                        rs.getLong("id"), rs.getString("name"), rs.getString("email"), rs.getString("role")), id);
    }

    /** Adds the user, or changes their role if they are already a member. Does nothing if either doesn't exist. */
    public void saveMember(long id, long userId, Role role) {
        jdbc.update("""
                INSERT INTO user_namespaces (user_id, namespace_id, role)
                SELECT u.id, n.id, ? FROM users u JOIN namespaces n ON n.id = ? WHERE u.id = ?
                ON DUPLICATE KEY UPDATE role = ?
                """, role.name(), id, userId, role.name());
    }

    public void removeMember(long id, long userId) {
        jdbc.update("DELETE FROM user_namespaces WHERE namespace_id = ? AND user_id = ?", id, userId);
    }
}
