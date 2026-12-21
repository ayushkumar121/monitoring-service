-- Transactions kept whole, with the database calls they made: for each app instance and minute, the
-- slowest of each transaction and up to 10 failed ones. Their counts and durations are in endpoint_metrics.
CREATE TABLE transaction_traces (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id        BIGINT NOT NULL,
    trace_id          CHAR(32) NOT NULL COMMENT 'Made by the agent, so a resent batch is skipped',
    instance          CHAR(36) NOT NULL,
    window_start      BIGINT NOT NULL COMMENT 'When it started, epoch milliseconds',
    method            VARCHAR(10) NOT NULL COMMENT 'JOB for scheduled and async methods',
    route             VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    status            SMALLINT NOT NULL,
    duration_micros   BIGINT NOT NULL,
    db_calls          BIGINT NOT NULL,
    db_micros         BIGINT NOT NULL,
    error_fingerprint CHAR(64) NULL COMMENT 'Matches errors.fingerprint',
    error_type        VARCHAR(255) NULL,
    error_message     TEXT CHARACTER SET utf8mb4 NULL,
    segments          MEDIUMTEXT CHARACTER SET utf8mb4 NOT NULL COMMENT 'JSON list of database calls',
    truncated         BOOLEAN NOT NULL COMMENT 'Whether some database calls were left out',
    UNIQUE (service_id, trace_id),
    INDEX (service_id, window_start),
    INDEX (service_id, method, route, window_start),
    INDEX (service_id, error_fingerprint, window_start),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);
