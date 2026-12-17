import {
  BadRequestException,
  Controller,
  Headers,
  HttpCode,
  HttpStatus,
  Post,
  Req,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import type { RawBodyRequest } from '@nestjs/common';
import type { Request } from 'express';
import { Public } from '../auth/decorators/public.decorator';
import { WebhooksService } from './webhooks.service';

@ApiTags('webhooks')
@Controller('webhooks')
export class StripeWebhookController {
  constructor(private readonly webhooks: WebhooksService) {}

  @Post('stripe')
  @Public()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Stripe webhook — verifies signature (STRIPE_WEBHOOK_SECRET); paid on payment_intent.succeeded; refunds/failures/disputes sync booking payment status',
  })
  async stripe(
    @Req() req: RawBodyRequest<Request>,
    @Headers('stripe-signature') signature?: string,
  ) {
    const raw = req.rawBody;
    if (!raw || !Buffer.isBuffer(raw)) {
      throw new BadRequestException(
        'Raw body required for Stripe signature verification',
      );
    }
    try {
      return await this.webhooks.handleStripeWebhook(raw, signature);
    } catch (e) {
      // Transient: booking race, Stripe settle/retrieve flaky, Stripe unset —
      // return 503 so Stripe retries. Permanent client/signature errors stay 400.
      if (e instanceof ServiceUnavailableException) {
        throw e;
      }
      const message = e instanceof Error ? e.message : 'Invalid Stripe webhook';
      if (
        message.includes('Booking not yet available for PaymentIntent') ||
        /could not settle/i.test(message) ||
        /Stripe is not configured/i.test(message) ||
        /retry later/i.test(message)
      ) {
        throw new ServiceUnavailableException(message);
      }
      throw new BadRequestException(message);
    }
  }
}
