-- One row per endpoint, status and app instance for each 10-second window.
-- bucket_0..bucket_11 count requests by duration; LatencyBuckets has the limits.
CREATE TABLE endpoint_metrics (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id   BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    method       VARCHAR(10) NOT NULL,
    route        VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    status       SMALLINT NOT NULL,
    requests     BIGINT NOT NULL,
    total_micros BIGINT NOT NULL,
    max_micros   BIGINT NOT NULL,
    bucket_0     BIGINT NOT NULL,
    bucket_1     BIGINT NOT NULL,
    bucket_2     BIGINT NOT NULL,
    bucket_3     BIGINT NOT NULL,
    bucket_4     BIGINT NOT NULL,
    bucket_5     BIGINT NOT NULL,
    bucket_6     BIGINT NOT NULL,
    bucket_7     BIGINT NOT NULL,
    bucket_8     BIGINT NOT NULL,
    bucket_9     BIGINT NOT NULL,
    bucket_10    BIGINT NOT NULL,
    bucket_11    BIGINT NOT NULL,
    UNIQUE (service_id, window_start, instance, method, route, status),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);
