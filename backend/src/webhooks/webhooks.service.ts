import { Injectable, Logger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { PaymentWebhookEventEntity } from '../admin/entities/payment-webhook-event.entity';
import { BookingsService } from '../bookings/bookings.service';
import { BookingsStripeService } from '../bookings/bookings-stripe.service';

type StripeEventObject = {
  id?: string;
  payment_intent?: string | { id?: string } | null;
  charge?: string | { id?: string } | null;
  /** Charge.amount — smallest currency unit. */
  amount?: number;
  /** Charge.amount_refunded — smallest currency unit. */
  amount_refunded?: number;
  /** Charge.refunded — true only when fully refunded. */
  refunded?: boolean;
};

type StripeEventLike = {
  id?: string;
  type: string;
  data: { object: StripeEventObject };
};

function isPgUniqueViolation(e: unknown): boolean {
  const code =
    e &&
    typeof e === 'object' &&
    'driverError' in e &&
    e.driverError &&
    typeof e.driverError === 'object' &&
    'code' in e.driverError
      ? String((e.driverError as { code?: string }).code ?? '')
      : e && typeof e === 'object' && 'code' in e
        ? String((e as { code?: string }).code ?? '')
        : '';
  return code === '23505';
}

function paymentIntentIdFromEventObject(obj: StripeEventObject): string | null {
  if (typeof obj.id === 'string' && obj.id.startsWith('pi_')) {
    return obj.id;
  }
  const pi = obj.payment_intent;
  if (typeof pi === 'string' && pi.startsWith('pi_')) {
    return pi;
  }
  if (pi && typeof pi === 'object' && typeof pi.id === 'string' && pi.id.startsWith('pi_')) {
    return pi.id;
  }
  return null;
}

@Injectable()
export class WebhooksService {
  private readonly logger = new Logger(WebhooksService.name);

  constructor(
    @InjectRepository(PaymentWebhookEventEntity)
    private readonly repo: Repository<PaymentWebhookEventEntity>,
    private readonly config: ConfigService,
    private readonly bookings: BookingsService,
    private readonly bookingsStripe: BookingsStripeService,
  ) {}

  async recordStripePayload(payload: Record<string, unknown>) {
    const eventType =
      typeof payload.type === 'string' ? payload.type : null;
    const externalEventId =
      typeof payload.id === 'string' && payload.id.startsWith('evt_')
        ? payload.id
        : null;
    const row = this.repo.create({
      provider: 'stripe',
      eventType,
      externalEventId,
      payload,
    });
    return this.repo.save(row);
  }

  /**
   * Persist Stripe event; returns false when `evt_…` was already claimed (retry/idempotent).
   */
  private async claimStripeEvent(
    event: StripeEventLike,
  ): Promise<'claimed' | 'duplicate'> {
    const payload = event as unknown as Record<string, unknown>;
    const eventType = typeof event.type === 'string' ? event.type : null;
    const externalEventId =
      typeof event.id === 'string' && event.id.startsWith('evt_')
        ? event.id
        : null;
    try {
      await this.repo.insert({
        provider: 'stripe',
        eventType,
        externalEventId,
        payload,
      });
      return 'claimed';
    } catch (e) {
      if (externalEventId && isPgUniqueViolation(e)) {
        this.logger.log(
          `Stripe event ${externalEventId} already processed; skipping side effects`,
        );
        return 'duplicate';
      }
      throw e;
    }
  }

  /**
   * Verify Stripe signature, persist event, mark booking paid on PI success,
   * and sync refunds / failures / disputes from the Dashboard.
   *
   * Dashboard must enable: payment_intent.succeeded, charge.refunded,
   * payment_intent.payment_failed, payment_intent.canceled,
   * charge.dispute.created (see backend/docs/STRIPE_WEBHOOK_EVENTS.md).
   */
  async handleStripeWebhook(
    rawBody: Buffer,
    signature: string | undefined,
  ): Promise<{ received: boolean }> {
    const stripe = this.bookingsStripe.getStripe();
    const webhookSecret = this.config.get<string>('STRIPE_WEBHOOK_SECRET')?.trim();

    let event: StripeEventLike;
    if (stripe && webhookSecret && signature) {
      try {
        event = stripe.webhooks.constructEvent(
          rawBody,
          signature,
          webhookSecret,
        ) as StripeEventLike;
      } catch (e) {
        this.logger.warn(
          `Stripe signature verify failed: ${e instanceof Error ? e.message : String(e)}`,
        );
        throw e;
      }
    } else if (!webhookSecret) {
      if (process.env.NODE_ENV === 'production') {
        throw new Error('STRIPE_WEBHOOK_SECRET is required in production');
      }
      event = JSON.parse(rawBody.toString('utf8')) as StripeEventLike;
      this.logger.warn('Stripe webhook accepted without signature (non-production)');
    } else {
      throw new Error('Stripe is not configured');
    }

    const claim = await this.claimStripeEvent(event);
    if (claim === 'duplicate') {
      return { received: true };
    }

    const externalEventId =
      typeof event.id === 'string' && event.id.startsWith('evt_')
        ? event.id
        : null;

    try {
      if (event.type === 'payment_intent.succeeded') {
        const piId = event.data?.object?.id;
        if (typeof piId === 'string' && piId.startsWith('pi_')) {
          const marked = await this.bookings.markPaidByPaymentIntentId(piId);
          if (!marked) {
            // Race window: client often creates the booking right after PaymentSheet.
            // Keep returning 503 briefly so Stripe retries. Past that, reclaim from
            // PI metadata so a succeeded charge is never stranded without a booking.
            const stripeClient = this.bookingsStripe.getStripe();
            let ageMs = 0;
            if (stripeClient) {
              try {
                const intent = await stripeClient.paymentIntents.retrieve(piId);
                ageMs = Date.now() - intent.created * 1000;
              } catch {
                ageMs = 0;
              }
            }
            const raceWindowMs = 2 * 60 * 1000;
            if (ageMs < raceWindowMs) {
              this.logger.warn(
                `No booking found for PaymentIntent ${piId} (age=${Math.round(ageMs / 1000)}s); signaling retry`,
              );
              throw new Error(
                `Booking not yet available for PaymentIntent ${piId}`,
              );
            }
            this.logger.warn(
              `No booking for succeeded PaymentIntent ${piId} after race window; reclaiming from metadata`,
            );
            await this.bookings.reclaimOrphanPaymentIntent(piId, {
              asAdmin: true,
            });
          }
        }
      } else if (event.type === 'charge.refunded') {
        const chargeObj = event.data?.object ?? {};
        const piId = paymentIntentIdFromEventObject(chargeObj);
        const refundId =
          typeof chargeObj.id === 'string' && chargeObj.id.startsWith('re_')
            ? chargeObj.id
            : typeof chargeObj.id === 'string' && chargeObj.id.startsWith('ch_')
              ? chargeObj.id
              : null;
        const amount =
          typeof chargeObj.amount === 'number' ? chargeObj.amount : null;
        const amountRefunded =
          typeof chargeObj.amount_refunded === 'number'
            ? chargeObj.amount_refunded
            : null;
        const fullyRefunded =
          chargeObj.refunded === true ||
          (amount !== null &&
            amountRefunded !== null &&
            amount > 0 &&
            amountRefunded >= amount);
        if (piId) {
          const ok = await this.bookings.markRefundedByPaymentIntentId(piId, {
            refundId,
            amount,
            amountRefunded,
            fullyRefunded,
          });
          if (!ok) {
            this.logger.warn(
              `charge.refunded: no booking for PaymentIntent ${piId}`,
            );
          }
        } else {
          this.logger.warn('charge.refunded: missing payment_intent on charge');
        }
      } else if (
        event.type === 'payment_intent.payment_failed' ||
        event.type === 'payment_intent.canceled'
      ) {
        const piId = event.data?.object?.id;
        if (typeof piId === 'string' && piId.startsWith('pi_')) {
          const ok =
            await this.bookings.markPaymentFailedByPaymentIntentId(piId);
          if (!ok) {
            this.logger.warn(
              `${event.type}: no booking for ${piId}`,
            );
          }
        }
      } else if (event.type === 'charge.dispute.created') {
        const obj = event.data?.object ?? {};
        const piId = paymentIntentIdFromEventObject(obj);
        const disputeId =
          typeof obj.id === 'string' && obj.id.startsWith('dp_')
            ? obj.id
            : null;
        if (piId) {
          const ok = await this.bookings.markDisputedByPaymentIntentId(piId, {
            disputeId,
          });
          if (!ok) {
            this.logger.warn(
              `charge.dispute.created: no booking for PaymentIntent ${piId}`,
            );
          }
        } else {
          this.logger.warn('charge.dispute.created: missing payment_intent');
        }
      }
    } catch (e) {
      // Release claim so Stripe can retry (e.g. booking race → 503).
      if (externalEventId) {
        try {
          await this.repo.delete({
            provider: 'stripe',
            externalEventId,
          });
        } catch (delErr) {
          this.logger.warn(
            `Failed to release Stripe event claim ${externalEventId}: ${
              delErr instanceof Error ? delErr.message : String(delErr)
            }`,
          );
        }
      }
      throw e;
    }

    return { received: true };
  }
}
