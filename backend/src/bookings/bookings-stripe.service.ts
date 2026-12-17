import {
  BadRequestException,
  Injectable,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import Stripe from 'stripe';
import {
  resolvePaymentIntentPrice,
  type PaymentIntentPricingInput,
} from './booking-pricing';
import {
  assertPaymentIntentMetadataMatchesBooking,
  type BookingPaymentAttachContext,
} from './payment-intent-binding';

type StripeClient = InstanceType<typeof Stripe>;

/**
 * Optional Stripe PaymentIntent for online booking deposits (same contract for iOS/Android).
 * Requires STRIPE_SECRET_KEY. Amounts are always priced server-side from catalog/trip rows.
 * Metadata binds the PI to booking context so it cannot be reused on a different booking.
 */
@Injectable()
export class BookingsStripeService {
  private readonly stripe: StripeClient | null;

  constructor(
    private readonly config: ConfigService,
    @InjectDataSource()
    private readonly dataSource: DataSource,
  ) {
    const secret = this.config.get<string>('STRIPE_SECRET_KEY')?.trim();
    this.stripe = secret ? new Stripe(secret) : null;
  }

  isEnabled(): boolean {
    return this.stripe != null;
  }

  getStripe(): StripeClient | null {
    return this.stripe;
  }

  async createPaymentIntent(input: PaymentIntentPricingInput): Promise<{
    clientSecret: string;
    paymentIntentId: string;
    publishableKey: string | null;
    amount: number;
    currency: string;
  }> {
    if (!this.stripe) {
      throw new ServiceUnavailableException(
        'Stripe is not configured (set STRIPE_SECRET_KEY on the server)',
      );
    }

    const priced = await resolvePaymentIntentPrice(this.dataSource, input);
    const cur = priced.currency.trim().toLowerCase();
    if (!/^[a-z]{3}$/.test(cur)) {
      throw new BadRequestException('currency must be a 3-letter ISO code');
    }
    const unitAmount = Math.round(priced.amount * 100);
    if (!Number.isFinite(unitAmount) || unitAmount <= 0) {
      throw new BadRequestException('invalid amount');
    }

    const intent = await this.stripe.paymentIntents.create({
      amount: unitAmount,
      currency: cur,
      metadata: priced.metadata,
      automatic_payment_methods: { enabled: true },
    });
    const publishableKey =
      this.config.get<string>('STRIPE_PUBLISHABLE_KEY')?.trim() || null;
    if (!intent.client_secret) {
      throw new ServiceUnavailableException('Stripe did not return client_secret');
    }
    return {
      clientSecret: intent.client_secret,
      paymentIntentId: intent.id,
      publishableKey,
      amount: priced.amount,
      currency: priced.currency,
    };
  }

  /**
   * Load a PaymentIntent and verify its bound metadata matches the booking context.
   * Amount/currency for the booking row come from Stripe (never the client body).
   */
  async assertPaymentIntentForBooking(
    paymentIntentId: string,
    ctx: BookingPaymentAttachContext,
  ): Promise<{
    amount: number;
    currency: string;
    status: string;
    /** Stripe amount in cents (amount_received when set, else amount). */
    amountCents: number;
    metadata: Record<string, string>;
  }> {
    if (!this.stripe) {
      throw new ServiceUnavailableException(
        'Stripe is not configured (set STRIPE_SECRET_KEY on the server)',
      );
    }
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      throw new BadRequestException('Invalid PaymentIntent id');
    }
    const intent = await this.stripe.paymentIntents.retrieve(pi);
    assertPaymentIntentMetadataMatchesBooking(
      intent.metadata as Record<string, string>,
      intent.amount,
      String(intent.currency || ''),
      ctx,
    );
    const currency = String(intent.currency || 'usd').toUpperCase();
    const amountCents =
      intent.amount_received > 0 ? intent.amount_received : intent.amount;
    return {
      amount: amountCents / 100,
      currency,
      status: intent.status,
      amountCents,
      metadata: (intent.metadata ?? {}) as Record<string, string>,
    };
  }

  /**
   * Same metadata check used by the webhook after amount_received validation.
   */
  assertIntentMetadataForBookingRow(
    intent: {
      amount: number;
      currency: string;
      metadata?: Record<string, string> | null;
    },
    ctx: BookingPaymentAttachContext,
  ): void {
    assertPaymentIntentMetadataMatchesBooking(
      intent.metadata ?? undefined,
      intent.amount,
      String(intent.currency || ''),
      ctx,
    );
  }

  /**
   * Best-effort cancel of an unpaid PaymentIntent owned by `userId` (PI metadata).
   * Safe statuses only — never cancels succeeded / processing / requires_capture.
   * Idempotent when already canceled. Used when the user dismisses PaymentSheet
   * so orphan open PIs do not linger (and any soft-hold tied to them can expire cleanly).
   */
  async cancelUnpaidPaymentIntentForUser(
    userId: string,
    paymentIntentId: string,
  ): Promise<{ canceled: boolean; status: string }> {
    if (!this.stripe) {
      throw new ServiceUnavailableException(
        'Stripe is not configured (set STRIPE_SECRET_KEY on the server)',
      );
    }
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      throw new BadRequestException('Invalid PaymentIntent id');
    }
    const intent = await this.stripe.paymentIntents.retrieve(pi);
    const owner = String(intent.metadata?.userId ?? '').trim();
    if (!owner || owner !== userId) {
      throw new BadRequestException('PaymentIntent does not belong to this user');
    }
    const status = String(intent.status || '');
    if (status === 'canceled') {
      return { canceled: true, status };
    }
    const cancellable = new Set([
      'requires_payment_method',
      'requires_confirmation',
      'requires_action',
    ]);
    if (!cancellable.has(status)) {
      // Not safe to cancel (processing / succeeded / requires_capture) — no-op.
      return { canceled: false, status };
    }
    const canceled = await this.stripe.paymentIntents.cancel(pi);
    return {
      canceled: true,
      status: String(canceled.status || 'canceled'),
    };
  }
}
