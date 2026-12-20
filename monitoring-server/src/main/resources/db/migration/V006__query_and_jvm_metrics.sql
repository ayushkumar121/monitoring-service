-- SQL text with its values replaced by "?", stored once per service.
CREATE TABLE queries (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id BIGINT NOT NULL,
    sql_hash   CHAR(64) NOT NULL,
    sql_text   TEXT CHARACTER SET utf8mb4 NOT NULL,
    UNIQUE (service_id, sql_hash),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);

-- One row per query and app instance for each 10-second window. LatencyBuckets has the bucket limits.
CREATE TABLE query_metrics (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    query_id     BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    requests     BIGINT NOT NULL,
    errors       BIGINT NOT NULL,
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
    UNIQUE (query_id, window_start, instance),
    FOREIGN KEY (query_id) REFERENCES queries (id) ON DELETE CASCADE
);

-- One row per app instance for each 10-second window.
CREATE TABLE jvm_metrics (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id    BIGINT NOT NULL,
    window_start  BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance      CHAR(36) NOT NULL,
    heap_used     BIGINT NOT NULL COMMENT 'Bytes',
    heap_max      BIGINT NOT NULL COMMENT 'Bytes',
    non_heap_used BIGINT NOT NULL COMMENT 'Bytes',
    threads       INT NOT NULL,
    gc_count      BIGINT NOT NULL,
    gc_millis     BIGINT NOT NULL,
    cpu_percent   DOUBLE NULL,
    UNIQUE (service_id, window_start, instance),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);
