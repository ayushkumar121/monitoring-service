ALTER TABLE user_namespaces
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'MEMBER' AFTER namespace_id,
    ADD CONSTRAINT chk_user_namespaces_role CHECK (role IN ('ADMIN', 'MEMBER'));
