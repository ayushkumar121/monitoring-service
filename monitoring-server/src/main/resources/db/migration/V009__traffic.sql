-- Where requests come from. One row per service, app instance and value for each minute.
CREATE TABLE traffic_ips (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id   BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    ip           VARCHAR(45) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '(other) or (unknown) if it has none',
    country      CHAR(2) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'ISO code, empty if unknown',
    requests     BIGINT NOT NULL,
    errors       BIGINT NOT NULL COMMENT '4xx and 5xx responses',
    UNIQUE (service_id, window_start, instance, ip),
    INDEX (window_start),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);

-- What the User-Agent header says. The header itself isn't stored.
CREATE TABLE traffic_clients (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id   BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    client       VARCHAR(50) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    device       VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    bot          BOOLEAN NOT NULL,
    requests     BIGINT NOT NULL,
    errors       BIGINT NOT NULL COMMENT '4xx and 5xx responses',
    UNIQUE (service_id, window_start, instance, client, device, bot),
    INDEX (window_start),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);

CREATE TABLE traffic_referrers (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id   BIGINT NOT NULL,
    window_start BIGINT NOT NULL COMMENT 'Epoch milliseconds',
    instance     CHAR(36) NOT NULL,
    referrer     VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Domain only, empty if there is none',
    requests     BIGINT NOT NULL,
    errors       BIGINT NOT NULL COMMENT '4xx and 5xx responses',
    UNIQUE (service_id, window_start, instance, referrer),
    INDEX (window_start),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);
