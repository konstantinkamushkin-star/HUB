-- One push token belongs to at most one user (account-switch reclaim).
-- Drop composite (userId, token); enforce global uniqueness on token.

ALTER TABLE user_push_devices
  DROP CONSTRAINT IF EXISTS user_push_devices_user_token;

-- Prefer newest row when the same token was registered under multiple users.
DELETE FROM user_push_devices a
USING user_push_devices b
WHERE a.token = b.token
  AND a.id <> b.id
  AND (
    a."updatedAt" < b."updatedAt"
    OR (a."updatedAt" = b."updatedAt" AND a.id::text < b.id::text)
  );

ALTER TABLE user_push_devices
  ADD CONSTRAINT user_push_devices_token_unique UNIQUE (token);
