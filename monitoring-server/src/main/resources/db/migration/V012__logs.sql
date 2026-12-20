-- Log lines, at the level chosen for each service.
CREATE TABLE logs (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id   BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Of the batch, in epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    line         SMALLINT NOT NULL COMMENT 'Position in the batch',
    logged_at    BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    level        VARCHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    logger       VARCHAR(255) CHARACTER SET utf8mb4 NOT NULL,
    thread       VARCHAR(255) CHARACTER SET utf8mb4 NOT NULL,
    endpoint     VARCHAR(255) CHARACTER SET utf8mb4 NULL COMMENT 'Null outside of requests',
    message      TEXT CHARACTER SET utf8mb4 NOT NULL,
    stack_trace  TEXT CHARACTER SET utf8mb4 NULL,
    UNIQUE (service_id, window_start, instance, line),
    INDEX (service_id, logged_at),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);

ALTER TABLE services
    ADD COLUMN log_days  INT NOT NULL DEFAULT 2,
    ADD COLUMN log_level VARCHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'WARN',
    ADD CONSTRAINT chk_services_logs CHECK (log_days > 0 AND log_level IN ('OFF', 'ERROR', 'WARN', 'INFO', 'DEBUG'));
