-- Optimistic concurrency for privacy flags (shareLocation, publicProfile, etc.).
ALTER TABLE users
  ADD COLUMN IF NOT EXISTS privacy_settings_rev INTEGER NOT NULL DEFAULT 0;

ALTER TABLE users
  DROP CONSTRAINT IF EXISTS users_privacy_settings_rev_nonneg;
ALTER TABLE users
  ADD CONSTRAINT users_privacy_settings_rev_nonneg
  CHECK (privacy_settings_rev >= 0);
