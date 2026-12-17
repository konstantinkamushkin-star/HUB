-- Allow booking.status = needs_review (Stripe dispute / payment freeze).
-- Capacity queries already treat non-cancelled/refunded rows as occupied;
-- needs_review keeps seats/gear held while ops resolve the chargeback.

ALTER TABLE bookings
  DROP CONSTRAINT IF EXISTS bookings_status_check;

ALTER TABLE bookings
  ADD CONSTRAINT bookings_status_check
  CHECK (status IN (
    'pending',
    'quoted',
    'confirmed',
    'completed',
    'cancelled',
    'refunded',
    'needs_review'
  ));
