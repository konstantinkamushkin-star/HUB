-- Optional map-picked coordinates for dive logs (Android/iOS add-dive map picker).
ALTER TABLE dive_logs
  ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION NULL,
  ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION NULL;
