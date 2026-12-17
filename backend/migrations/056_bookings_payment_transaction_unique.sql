-- One Stripe PaymentIntent may fund only one booking (blocks PI reuse / double-attach).
CREATE UNIQUE INDEX IF NOT EXISTS idx_bookings_payment_transaction_id
ON bookings ((payment->>'transactionId'))
WHERE payment->>'transactionId' IS NOT NULL
  AND payment->>'transactionId' <> ''
  AND payment->>'transactionId' LIKE 'pi_%';
