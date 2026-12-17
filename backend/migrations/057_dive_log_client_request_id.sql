-- Client idempotency key for dive-log creates (offline flush / timeout retries).
ALTER TABLE dive_logs
  ADD COLUMN IF NOT EXISTS "clientRequestId" UUID NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_dive_logs_user_client_request_id
  ON dive_logs ("userId", "clientRequestId")
  WHERE "clientRequestId" IS NOT NULL AND "deletedAt" IS NULL;
