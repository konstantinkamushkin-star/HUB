-- Course list/booking price honesty: nullable amount means "on request".
ALTER TABLE courses
  ADD COLUMN IF NOT EXISTS price_amount NUMERIC(12, 2) CHECK (price_amount IS NULL OR price_amount >= 0),
  ADD COLUMN IF NOT EXISTS currency VARCHAR(8);

COMMENT ON COLUMN courses.price_amount IS 'Quoted course price; NULL = price on request / confirmed by center';
COMMENT ON COLUMN courses.currency IS 'ISO currency for price_amount; ignored when price_amount is NULL';
