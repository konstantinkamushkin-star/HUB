# Stripe webhook events (Dashboard)

Endpoint: `POST /api/webhooks/stripe`  
Secret: `STRIPE_WEBHOOK_SECRET` (required in production)

## Events to enable in Stripe Dashboard

Create (or edit) the webhook endpoint pointing at your API and enable **exactly** these event types:

| Event | Handler effect |
|-------|----------------|
| `payment_intent.succeeded` | Mark booking paid (`payment.transactionId` = PI id); orphan reclaim after 2m race window. Permanent amount/metadata mismatches **auto-refund/cancel** the PI (disputes stay `needs_review`). |
| `charge.refunded` | **Full** refund only (`amount_refunded >= amount` or `refunded=true`): mark booking `refunded`, release trip seats / gear holds. Partial refunds (or missing amount hints without an explicit full flag) record progress and **keep** capacity. |
| `payment_intent.payment_failed` | Cancel unpaid card booking, release seats / gear |
| `payment_intent.canceled` | Same as payment_failed — frees gear soft-holds when an incomplete PI is canceled |
| `charge.dispute.created` | Escalate booking payment to `needs_review` for ops (no auto-refund) |

Implementation: `backend/src/webhooks/webhooks.service.ts` (+ booking sync in `bookings.service.ts`).

## Ops checklist

1. Dashboard → Developers → Webhooks → Add endpoint → URL `https://<api-host>/api/webhooks/stripe`
2. Select the five events above (do not rely on “send all events” in production unless you accept unused noise in `payment_webhook_events`).
3. Copy the signing secret into `STRIPE_WEBHOOK_SECRET`.
4. Confirm `STRIPE_SECRET_KEY` matches the same Stripe mode (test vs live) as the webhook.

## Idempotency

Stripe may retry delivery. Events are claimed by Stripe `evt_…` id (`payment_webhook_events.external_event_id`); duplicates ack `200` without re-applying side effects. If side-effect handling throws (e.g. booking race → 503), the claim is released so the retry can run again.
