package com.ayush.monitoring.demo.server.dashboard.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Every query here only touches namespaces where the given user is an ADMIN. */
@Repository
@RequiredArgsConstructor
public class ApiKeyRepository {

    private final JdbcClient jdbc;

    public List<NamespaceView> findNamespacesAdministeredBy(String email) {
        return jdbc.sql("""
                        SELECT n.id, n.name
                        FROM namespaces n
                        JOIN user_namespaces un ON un.namespace_id = n.id
                        JOIN users u ON u.id = un.user_id
                        WHERE u.email = ? AND un.role = 'ADMIN'
                        ORDER BY n.name
                        """)
                .param(email)
                .query((rs, rowNum) -> new NamespaceView(rs.getLong("id"), rs.getString("name")))
                .list();
    }

    public List<ApiKeyView> findAllForAdmin(String email) {
        return jdbc.sql("""
                        SELECT k.id, k.name, n.name AS namespace, k.created_at, k.revoked_at
                        FROM api_keys k
                        JOIN namespaces n ON n.id = k.namespace_id
                        JOIN user_namespaces un ON un.namespace_id = k.namespace_id
                        JOIN users u ON u.id = un.user_id
                        WHERE u.email = ? AND un.role = 'ADMIN'
                        ORDER BY n.name, k.created_at DESC, k.id DESC
                        """)
                .param(email)
                .query((rs, rowNum) -> new ApiKeyView(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("namespace"),
                        rs.getTimestamp("created_at").toLocalDateTime(),
                        rs.getTimestamp("revoked_at") != null))
                .list();
    }

    /** Returns false if the user is not an admin of the namespace. */
    public boolean create(String email, long namespaceId, String name, String keyHash) {
        return jdbc.sql("""
                        INSERT INTO api_keys (namespace_id, name, key_hash)
                        SELECT un.namespace_id, ?, ?
                        FROM user_namespaces un
                        JOIN users u ON u.id = un.user_id
                        WHERE u.email = ? AND un.namespace_id = ? AND un.role = 'ADMIN'
                        """)
                .param(name)
                .param(keyHash)
                .param(email)
                .param(namespaceId)
                .update() == 1;
    }

    /** Returns false if there is no such active key in a namespace the user administers. */
    public boolean revoke(String email, long keyId) {
        return jdbc.sql("""
                        UPDATE api_keys k
                        JOIN user_namespaces un ON un.namespace_id = k.namespace_id
                        JOIN users u ON u.id = un.user_id
                        SET k.revoked_at = CURRENT_TIMESTAMP
                        WHERE k.id = ? AND k.revoked_at IS NULL AND u.email = ? AND un.role = 'ADMIN'
                        """)
                .param(keyId)
                .param(email)
                .update() == 1;
    }
}
