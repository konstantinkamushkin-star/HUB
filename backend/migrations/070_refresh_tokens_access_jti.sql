-- Bind the current access JWT jti to each refresh tip so single-device logout
-- can denylist access even when the client omits accessToken (refresh-only).
ALTER TABLE refresh_tokens
  ADD COLUMN IF NOT EXISTS access_jti UUID NULL;

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_access_jti
  ON refresh_tokens (access_jti)
  WHERE access_jti IS NOT NULL;
