CREATE TABLE user_namespaces (
    user_id      BIGINT NOT NULL,
    namespace_id BIGINT NOT NULL,
    created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, namespace_id),
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    FOREIGN KEY (namespace_id) REFERENCES namespaces (id) ON DELETE CASCADE
);
