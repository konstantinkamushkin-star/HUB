import {
  Entity,
  PrimaryGeneratedColumn,
  Column,
  CreateDateColumn,
  UpdateDateColumn,
  Index,
} from 'typeorm';
import { DiveLogModerationStatus } from '../../common/statuses';

@Entity('dive_logs')
@Index(['userId'])
@Index(['date'])
export class DiveLogEntity {
  @PrimaryGeneratedColumn('uuid')
  id: string;

  @Column({ type: 'uuid' })
  userId: string;

  @Column({ type: 'uuid', nullable: true })
  diveSiteId: string | null;

  @Column({ type: 'uuid', nullable: true })
  diveCenterId: string | null;

  @Column({ type: 'varchar', length: 255, nullable: true })
  buddy: string | null;

  /** ISO country name/code when known (from site or client). */
  @Column({ type: 'varchar', length: 128, nullable: true })
  country: string | null;

  /** Custom dive title; when null, clients show reef/site + date. */
  @Column({ type: 'varchar', length: 255, nullable: true })
  title: string | null;

  /** Free-text place label (optional), independent of diveSiteId. */
  @Column({ type: 'varchar', length: 255, nullable: true })
  locationName: string | null;

  /** Optional map pin (manual pick or copied from dive site). */
  @Column({ type: 'double precision', nullable: true })
  latitude: number | null;

  @Column({ type: 'double precision', nullable: true })
  longitude: number | null;

  @Column({ type: 'date' })
  date: string;

  @Column({ type: 'timestamptz', nullable: true })
  startTime: Date | null;

  @Column({ type: 'timestamptz', nullable: true })
  endTime: Date | null;

  @Column({ type: 'int' })
  duration: number;

  @Column({ type: 'double precision' })
  maxDepth: number;

  @Column({ type: 'double precision', nullable: true })
  averageDepth: number | null;

  @Column({ type: 'double precision', nullable: true })
  waterTemperature: number | null;

  @Column({ type: 'double precision', nullable: true })
  visibility: number | null;

  @Column({ type: 'varchar', length: 64, nullable: true })
  current: string | null;

  @Column({ type: 'varchar', length: 64, nullable: true })
  diveType: string | null;

  @Column({ type: 'text', nullable: true })
  notes: string | null;

  @Column({ type: 'jsonb', default: () => "'[]'::jsonb" })
  photoUrls: string[];

  @Column({ type: 'jsonb', default: () => "'[]'::jsonb" })
  videoUrls: string[];

  @Column({ type: 'jsonb', default: () => "'[]'::jsonb" })
  fishSpecies: string[];

  @Column({ type: 'boolean', nullable: true })
  isPublished: boolean | null;

  /**
   * Optional client-generated UUID for create idempotency (offline flush / timeout retries).
   * Unique per user when set (partial unique index in migration 057).
   */
  @Column({ type: 'uuid', nullable: true })
  clientRequestId: string | null;

  @Column({
    type: 'varchar',
    length: 32,
    default: DiveLogModerationStatus.PUBLISHED,
  })
  @Index()
  moderationStatus: string;

  @Column({ type: 'timestamp', nullable: true })
  deletedAt?: Date;

  @CreateDateColumn()
  createdAt: Date;

  @UpdateDateColumn()
  updatedAt: Date;
}
