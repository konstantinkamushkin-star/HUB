import { IsString, Matches, MaxLength } from 'class-validator';

/** Body for best-effort cancel of an unpaid PaymentIntent owned by the caller. */
export class CancelPaymentIntentDto {
  @IsString()
  @MaxLength(64)
  @Matches(/^pi_[A-Za-z0-9]+$/, {
    message: 'paymentIntentId must be a Stripe PaymentIntent id (pi_…)',
  })
  paymentIntentId: string;
}
