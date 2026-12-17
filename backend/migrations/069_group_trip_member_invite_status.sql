-- Group trip membership: pending invite vs accepted member (chat only after accept).

ALTER TABLE group_trip_members
  ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'accepted';

-- Existing rows stay accepted. Organizer rows must remain accepted.
UPDATE group_trip_members
SET status = 'accepted'
WHERE status IS NULL OR TRIM(status) = '';

CREATE INDEX IF NOT EXISTS idx_group_trip_members_status
  ON group_trip_members ("tripId", status);
