# Orphan PaymentIntent reclaim

## Problem

Online booking flow:

1. Client creates a Stripe PaymentIntent (`POST /api/bookings/payment-intent`).
2. User confirms in PaymentSheet → PI becomes `succeeded`.
3. Client creates the booking with `payment.transactionId = pi_…`.

If step 3 never succeeds (crash, timeout, network), money is captured but no booking row exists. The webhook (`payment_intent.succeeded`) previously only retried until Stripe gave up.

## Mitigations (server)

| Path | Who | Behavior |
|------|-----|----------|
| Webhook | Stripe | First ~2 minutes after PI create: return 503 so Stripe retries (race with client create). After that: **auto-reclaim** — create a `pending` booking from PI metadata with `payment.status=paid`. |
| `POST /api/bookings/reclaim-payment-intent` | Same user as PI `metadata.userId` | Idempotent reclaim / return existing booking. |
| `POST /api/admin/bookings/reclaim-payment-intent` | Billing/user admin | Same, any user. |
| `POST /api/bookings` | Booker | If PI already attached to this user’s booking (reclaim or prior create), **returns that booking** instead of erroring. If the row is an `[orphan-reclaim]` skeleton (empty participants / provisional note), **upgrades** it with the client’s date, participants, instructor, and notes while keeping `payment.status=paid`. |
| Trip reclaim seats | Server | When reclaiming a `tripId` PI, best-effort claim of `guests` spots with placeholder participants (skips if full / already on roster). |

## Metadata required

Bound at PI create time: `userId`, `diveCenterId`, `serviceId` \| `courseId` \| `tripId`, `guests`, `days`, `amountCents`, `currency`.

Optional (recommended): `bookingDate` / `bookingDateEnd` — clients should send these on PI create; trips also get schedule dates from the DB when omitted. Reclaim prefers metadata dates, then trip schedule, else provisional “today” with notes `[orphan-reclaim] … date is provisional`. Client create/retry upgrades the skeleton.

Trip capacity: PI create rejects when the trip is already full. If reclaim cannot claim seats (race / full), the PI is **auto-refunded** and the booking marked cancelled/refunded.

## Clients

- After Stripe confirm, if booking create / `bookTrip` fails, call `POST /api/bookings/reclaim-payment-intent` with the `pi_…` id (iOS + Android wizard / course / trip).
- Keep the confirmed PI for retry so a subsequent create can upgrade the skeleton with full details.
- Pass `bookingDate` / `bookingDateEnd` on `POST /api/bookings/payment-intent` whenever known.

## Ops

- Prefer client call to user reclaim after a failed create when the PI id is still known.
- Admin reclaim for support tickets when the client never recovered.
- Provisional-date / placeholder-participant bookings should be confirmed/adjusted by the dive center.
