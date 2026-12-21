-- When an agent last sent data for the service. Null until the first batch after this migration.
ALTER TABLE services
    ADD COLUMN last_seen_at TIMESTAMP NULL;
