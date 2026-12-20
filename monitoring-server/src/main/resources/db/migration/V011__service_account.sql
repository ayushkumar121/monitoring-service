-- The service account manages users and namespaces. The server creates it from environment variables.
ALTER TABLE users
    ADD COLUMN service_account BOOLEAN NOT NULL DEFAULT FALSE;
