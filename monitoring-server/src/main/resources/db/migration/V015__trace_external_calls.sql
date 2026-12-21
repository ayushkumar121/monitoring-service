-- Outgoing HTTP calls a transaction made. Its segments now hold these as well as database calls.
ALTER TABLE transaction_traces
    ADD COLUMN external_calls  BIGINT NOT NULL DEFAULT 0 AFTER db_micros,
    ADD COLUMN external_micros BIGINT NOT NULL DEFAULT 0 AFTER external_calls;
