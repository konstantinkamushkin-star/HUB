-- Client idempotency key for booking creates (Stripe confirm + create retries).
ALTER TABLE bookings
  ADD COLUMN IF NOT EXISTS client_request_id UUID NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_bookings_user_client_request_id
  ON bookings (user_id, client_request_id)
  WHERE client_request_id IS NOT NULL;
