-- Document + enforce: courses.price_amount is per-person for card PaymentIntents.
-- Server multiplies by participantsCount; clients must send matching estimates.
COMMENT ON COLUMN courses.price_amount IS
  'Per-person course price; NULL = on request. Card PaymentIntent amount = price_amount * guests.';
COMMENT ON COLUMN courses.currency IS
  'ISO currency for price_amount; ignored when price_amount is NULL';
