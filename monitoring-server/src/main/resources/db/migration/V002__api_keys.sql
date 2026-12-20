CREATE TABLE api_keys (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    namespace_id BIGINT NOT NULL,
    name         VARCHAR(100) NOT NULL,
    key_hash     CHAR(64) NOT NULL UNIQUE,
    created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at   TIMESTAMP NULL,
    FOREIGN KEY (namespace_id) REFERENCES namespaces (id)
);