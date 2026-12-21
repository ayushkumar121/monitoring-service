package com.ayush.monitoring.server.account;

import com.ayush.monitoring.server.admin.UserView;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Only for the service account, since nothing here is limited to a user's own namespaces.
 * The service account itself can't be changed, since that comes from environment variables.
 */
@Repository
@RequiredArgsConstructor
public class UserRepository {

    private final JdbcTemplate jdbc;

    public List<UserView> findAll() {
        Map<Long, List<UserView.Membership>> memberships = new HashMap<>();
        jdbc.query("""
                SELECT un.user_id, n.id, n.name, un.role
                FROM user_namespaces un
                JOIN namespaces n ON n.id = un.namespace_id
                ORDER BY n.name
                """, rs -> {
                    memberships.computeIfAbsent(rs.getLong("user_id"), id -> new ArrayList<>())
                            .add(new UserView.Membership(rs.getLong("id"), rs.getString("name"), rs.getString("role")));
                });
        return jdbc.query("SELECT id, name, email, service_account, created_at FROM users ORDER BY name, id",
                (rs, rowNum) -> new UserView(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getBoolean("service_account"),
                        rs.getTimestamp("created_at").toLocalDateTime(),
                        memberships.getOrDefault(rs.getLong("id"), List.of())));
    }

    /** Returns false if the email is already taken. */
    public boolean create(String name, String email, String hashedPassword) {
        return jdbc.update("INSERT IGNORE INTO users (name, email, hashed_password) VALUES (?, ?, ?)",
                name, email, hashedPassword) == 1;
    }

    /** Also logs the user out everywhere. Returns their email, or nothing if there is no such user. */
    @Transactional
    public Optional<String> changePassword(long id, String hashedPassword) {
        Optional<String> email = findEmail(id);
        email.ifPresent(e -> {
            jdbc.update("UPDATE users SET hashed_password = ? WHERE id = ?", hashedPassword, id);
            deleteSessions(e);
        });
        return email;
    }

    /** Also logs the user out everywhere. Returns false if there is no such user. */
    @Transactional
    public boolean delete(long id) {
        Optional<String> email = findEmail(id);
        email.ifPresent(e -> {
            jdbc.update("DELETE FROM users WHERE id = ?", id);
            deleteSessions(e);
        });
        return email.isPresent();
    }

    private Optional<String> findEmail(long id) {
        return jdbc.queryForList("SELECT email FROM users WHERE id = ? AND NOT service_account FOR UPDATE",
                String.class, id).stream().findFirst();
    }

    /** Creates the service account, or updates its password. Any earlier one is deleted. */
    @Transactional
    public void saveServiceAccount(String email, String hashedPassword) {
        for (String old : jdbc.queryForList("SELECT email FROM users WHERE service_account", String.class)) {
            deleteSessions(old);
        }
        jdbc.update("DELETE FROM users WHERE service_account AND email <> ?", email);
        jdbc.update("""
                INSERT INTO users (name, email, hashed_password, service_account)
                VALUES ('Service account', ?, ?, TRUE) AS new
                ON DUPLICATE KEY UPDATE hashed_password = new.hashed_password
                """, email, hashedPassword);
    }

    /** The email as stored, the password hash and whether it's the service account, if there is such a user. */
    public Optional<Login> findLogin(String email) {
        return jdbc.query("SELECT email, hashed_password, service_account FROM users WHERE email = ?",
                (rs, rowNum) -> new Login(rs.getString("email"), rs.getString("hashed_password"),
                        rs.getBoolean("service_account")),
                email).stream().findFirst();
    }

    public record Login(String email, String hashedPassword, boolean serviceAccount) {}

    /**
     * Not for the service account, whose password is an environment variable. Also logs the user out
     * everywhere except in the given session.
     */
    @Transactional
    public void changeOwnPassword(String email, String hashedPassword, String sessionId) {
        jdbc.update("UPDATE users SET hashed_password = ? WHERE email = ? AND NOT service_account", hashedPassword, email);
        jdbc.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ? AND SESSION_ID <> ?", email, sessionId);
    }

    private void deleteSessions(String email) {
        jdbc.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ?", email);
    }
}
