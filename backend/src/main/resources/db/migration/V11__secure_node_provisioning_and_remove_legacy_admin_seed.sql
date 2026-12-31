-- Backend-owned one-time node provisioning and hashed per-node credentials.
ALTER TABLE nodes ADD COLUMN IF NOT EXISTS device_secret_hash TEXT;

CREATE TABLE IF NOT EXISTS node_enrollment_tokens (
    id TEXT PRIMARY KEY,
    token_hash TEXT NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    installation_id TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_node_enrollment_tokens_expiry
    ON node_enrollment_tokens (expires_at);

-- Retire only the unchanged legacy bootstrap account created by V8. If an
-- administrator has already changed the password, this row is preserved.
DELETE FROM users
WHERE id = 'admin-bootstrap-001'
  AND username = 'bchbenjamin'
  AND password_hash = '$2b$12$E3IyCWXRnIn7uki.g4xUVOkSWfhLthhD37kBtDrJqiln7zRUVJ8YC';
