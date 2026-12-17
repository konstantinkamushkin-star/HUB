-- Durable access-JWT denylist / user revoke epoch (survives Redis outage).
-- Redis remains the fast path; Postgres is the fail-closed source of truth.

CREATE TABLE IF NOT EXISTS access_token_denylist (
  jti TEXT PRIMARY KEY,
  expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_access_token_denylist_expires
  ON access_token_denylist (expires_at);

CREATE TABLE IF NOT EXISTS access_user_revoke_epoch (
  user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  epoch_sec BIGINT NOT NULL,
  expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_access_user_revoke_epoch_expires
  ON access_user_revoke_epoch (expires_at);
