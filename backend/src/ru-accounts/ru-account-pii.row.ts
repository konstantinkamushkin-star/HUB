import { Column, Entity, PrimaryColumn, UpdateDateColumn } from 'typeorm';

/** Personal data of Russian accounts. This table lives only on the RU Postgres. */
@Entity('ru_account_pii')
export class RuAccountPiiRow {
  @PrimaryColumn('uuid')
  id: string;

  @Column({ unique: true })
  email: string;

  @Column({ type: 'varchar', length: 32, nullable: true, unique: true })
  username?: string | null;

  @Column({ name: 'apple_sub', type: 'varchar', length: 255, nullable: true, unique: true })
  appleSub?: string | null;

  @Column({ name: 'google_sub', type: 'varchar', length: 255, nullable: true, unique: true })
  googleSub?: string | null;

  @Column({ type: 'varchar', length: 50, nullable: true })
  phone?: string | null;

  @Column({ type: 'jsonb' })
  payload: Record<string, unknown>;

  @UpdateDateColumn({ name: 'updated_at' })
  updatedAt: Date;
}
