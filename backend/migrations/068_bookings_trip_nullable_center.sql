-- Allow trip booking holds without a dive center (instructor/user-organized trips).
-- Non-trip bookings still require dive_center_id.

ALTER TABLE bookings
  ALTER COLUMN dive_center_id DROP NOT NULL;

ALTER TABLE bookings
  DROP CONSTRAINT IF EXISTS bookings_center_or_trip_chk;

ALTER TABLE bookings
  ADD CONSTRAINT bookings_center_or_trip_chk
  CHECK (
    dive_center_id IS NOT NULL
    OR service_id ILIKE 'trip:%'
  );
