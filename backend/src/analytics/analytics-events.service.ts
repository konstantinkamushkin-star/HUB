import { Injectable, Logger } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { AnalyticsEventEntity } from '../admin/entities/analytics-event.entity';
import { AUTH_FAILURE_EVENT } from './analytics.constants';

@Injectable()
export class AnalyticsEventsService {
  private readonly logger = new Logger(AnalyticsEventsService.name);

  constructor(
    @InjectRepository(AnalyticsEventEntity)
    private readonly eventsRepo: Repository<AnalyticsEventEntity>,
  ) {}

  async record(params: {
    name: string;
    properties?: Record<string, unknown> | null;
    userId?: string | null;
    sessionId?: string | null;
    source?: string | null;
  }): Promise<void> {
    try {
      await this.eventsRepo.save(
        this.eventsRepo.create({
          name: params.name,
          properties: params.properties ?? null,
          userId: params.userId ?? null,
          sessionId: params.sessionId ?? null,
          source: params.source ?? null,
        }),
      );
    } catch (error) {
      this.logger.warn(
        `Failed to record analytics event ${params.name}: ${
          error instanceof Error ? error.message : String(error)
        }`,
      );
    }
  }

  /** Fire-and-forget: never blocks the auth error response. */
  recordAuthFailure(action: string, reason: string): void {
    void this.record({
      name: AUTH_FAILURE_EVENT,
      source: 'api',
      properties: { action, reason },
    });
  }
}
