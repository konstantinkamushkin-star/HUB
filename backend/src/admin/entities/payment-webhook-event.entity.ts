import {
  Column,
  CreateDateColumn,
  Entity,
  Index,
  PrimaryGeneratedColumn,
} from 'typeorm';

@Entity('payment_webhook_events')
@Index(['provider'])
@Index(['createdAt'])
export class PaymentWebhookEventEntity {
  @PrimaryGeneratedColumn('uuid')
  id: string;

  @Column({ type: 'varchar', length: 32 })
  provider: string;

  @Column({ type: 'varchar', length: 128, nullable: true, name: 'event_type' })
  eventType: string | null;

  /** Provider event id (Stripe `evt_…`) for delivery idempotency. */
  @Column({
    type: 'varchar',
    length: 128,
    nullable: true,
    name: 'external_event_id',
  })
  externalEventId: string | null;

  @Column({ type: 'jsonb' })
  payload: Record<string, unknown>;

  @CreateDateColumn({ name: 'created_at' })
  createdAt: Date;
}
