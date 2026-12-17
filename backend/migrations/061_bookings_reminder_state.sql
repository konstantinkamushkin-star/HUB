-- Track booking_reminder push/inbox sends (24h-before and day-of).
ALTER TABLE bookings
  ADD COLUMN IF NOT EXISTS reminder_state JSONB NOT NULL DEFAULT '{}'::jsonb;

COMMENT ON COLUMN bookings.reminder_state IS
  'Keys: h24, dayOf — ISO timestamps when booking_reminder notifications were sent';
