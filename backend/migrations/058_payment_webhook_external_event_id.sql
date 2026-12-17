-- Stripe (and similar) event id for webhook delivery idempotency.
ALTER TABLE payment_webhook_events
  ADD COLUMN IF NOT EXISTS external_event_id VARCHAR(128) NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_payment_webhook_provider_external_event
  ON payment_webhook_events (provider, external_event_id)
  WHERE external_event_id IS NOT NULL AND external_event_id <> '';
