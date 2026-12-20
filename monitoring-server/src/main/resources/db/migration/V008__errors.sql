-- Unhandled exceptions, stored once for each type, place and stack trace.
CREATE TABLE errors (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id  BIGINT NOT NULL,
    fingerprint CHAR(64) NOT NULL,
    type        VARCHAR(255) NOT NULL,
    location    VARCHAR(300) NOT NULL,
    message     TEXT CHARACTER SET utf8mb4 NULL COMMENT 'From a recent one',
    stack_trace TEXT CHARACTER SET utf8mb4 NOT NULL COMMENT 'From a recent one',
    first_seen  BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    last_seen   BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    UNIQUE (service_id, fingerprint),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);

-- One row per error and app instance for each 10-second window.
CREATE TABLE error_metrics (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    error_id     BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    occurrences  BIGINT NOT NULL,
    UNIQUE (error_id, window_start, instance),
    FOREIGN KEY (error_id) REFERENCES errors (id) ON DELETE CASCADE
);
