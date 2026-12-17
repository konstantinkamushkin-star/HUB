import {
  Column,
  CreateDateColumn,
  Entity,
  Index,
  PrimaryGeneratedColumn,
} from 'typeorm';

@Entity('refresh_tokens')
@Index(['userId'])
export class RefreshTokenEntity {
  @PrimaryGeneratedColumn('uuid')
  id: string;

  @Column({ type: 'uuid', unique: true })
  jti: string;

  /**
   * Access JWT jti minted with this refresh tip. Used on logout when the
   * client omits accessToken so we can still denylist the live access JWT.
   */
  @Column({ type: 'uuid', name: 'access_jti', nullable: true })
  accessJti: string | null;

  @Column({ type: 'uuid', name: 'user_id' })
  userId: string;

  @Column({ type: 'timestamptz', name: 'expires_at' })
  expiresAt: Date;

  @Column({ type: 'timestamptz', name: 'revoked_at', nullable: true })
  revokedAt: Date | null;

  @Column({ type: 'uuid', name: 'replaced_by_jti', nullable: true })
  replacedByJti: string | null;

  @CreateDateColumn({ name: 'created_at' })
  createdAt: Date;
}
