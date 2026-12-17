import { IsString, Matches, MaxLength } from 'class-validator';

/** Body for reclaiming a succeeded PaymentIntent that has no booking row. */
export class ReclaimPaymentIntentDto {
  @IsString()
  @MaxLength(64)
  @Matches(/^pi_[A-Za-z0-9]+$/, {
    message: 'paymentIntentId must be a Stripe PaymentIntent id (pi_…)',
  })
  paymentIntentId: string;
}
