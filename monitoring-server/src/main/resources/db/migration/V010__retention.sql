-- How many days each service keeps its data. Older data is deleted.
ALTER TABLE services
    ADD COLUMN apm_days     INT NOT NULL DEFAULT 90,
    ADD COLUMN traffic_days INT NOT NULL DEFAULT 30,
    ADD CONSTRAINT chk_services_days CHECK (apm_days > 0 AND traffic_days > 0);

-- Data is now deleted per service, which the unique keys already cover.
ALTER TABLE traffic_ips DROP INDEX window_start;
ALTER TABLE traffic_clients DROP INDEX window_start;
ALTER TABLE traffic_referrers DROP INDEX window_start;
