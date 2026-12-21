-- The running copies of each service, one row per agent start. Times are epoch milliseconds.
CREATE TABLE service_instances (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    service_id    BIGINT NOT NULL,
    instance      CHAR(36) NOT NULL,
    name          VARCHAR(255) NULL COMMENT 'The hostname, or the agent''s instance-name',
    hostname      VARCHAR(255) NULL,
    ip            VARCHAR(45) NULL,
    pid           BIGINT NULL,
    jvm_version   VARCHAR(100) NULL,
    agent_version VARCHAR(50) NULL,
    started_at    BIGINT NULL COMMENT 'When the JVM started',
    first_seen    BIGINT NOT NULL,
    last_seen     BIGINT NOT NULL,
    UNIQUE (service_id, instance),
    INDEX (service_id, last_seen),
    FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
);

-- Instances from before this migration, without the details older agents don't send.
INSERT INTO service_instances (service_id, instance, first_seen, last_seen)
SELECT service_id, instance, MIN(window_start), MAX(window_start) + 10000
FROM jvm_metrics
GROUP BY service_id, instance;
