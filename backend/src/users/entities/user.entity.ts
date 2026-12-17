import {
  Entity,
  PrimaryGeneratedColumn,
  Column,
  CreateDateColumn,
  UpdateDateColumn,
  Index,
} from 'typeorm';
import {
  RiskLevel,
  UserAccountStatus,
  VerificationStatus,
} from '../../common/statuses';

@Entity('users')
@Index(['email'])
@Index(['role'])
export class User {
  @PrimaryGeneratedColumn('uuid')
  id: string;

  /**
   * Null when `dataRegion` is `ru`: the address lives only in the Russian account vault.
   * PostgreSQL unique allows many nulls.
   */
  @Column({ unique: true, nullable: true })
  email: string;

  @Column({ nullable: true })
  password: string;

  @Column({ nullable: true })
  firstName: string;

  @Column({ nullable: true })
  lastName: string;

  @Column({ nullable: true })
  avatarUrl?: string;

  @Column({ nullable: true })
  phone?: string;

  @Column({ type: 'date', nullable: true })
  dateOfBirth?: Date;

  @Column({ default: 'DIVER_BASIC' })
  role: string;

  @Column({
    type: 'varchar',
    length: 32,
    default: UserAccountStatus.ACTIVE,
  })
  @Index()
  accountStatus: string;

  @Column({
    type: 'varchar',
    length: 32,
    default: VerificationStatus.UNVERIFIED,
  })
  @Index()
  verificationStatus: string;

  @Column({
    type: 'varchar',
    length: 16,
    default: RiskLevel.NORMAL,
  })
  @Index()
  riskLevel: string;

  @Column({ nullable: true })
  subscriptionTier?: string;

  @Column({ type: 'timestamp', nullable: true })
  subscriptionExpiresAt?: Date;

  @Column({ default: 0 })
  totalDives: number;

  @Column({ default: 0 })
  totalDiveTime: number;

  @Column({ type: 'float', nullable: true })
  maxDepth?: number;

  @Column({ default: 'en' })
  language: string;

  @Column({ nullable: true })
  countryCode?: string;

  /**
   * `ru` — personal account fields are stored on the Russian server.
   * This database keeps the id and operational columns only.
   */
  @Column({ name: 'data_region', type: 'varchar', length: 8, default: 'intl' })
  dataRegion: string;

  /** Client-managed diver profile (onboarding, privacy, interests). */
  @Column({ name: 'diver_profile', type: 'jsonb', nullable: true })
  diverProfile?: Record<string, unknown> | null;

  /**
   * Unique public @handle (stored without @, lowercase, [a-z0-9_]{3,30}).
   * Mirrors `diver_profile.username` when set.
   */
  @Column({ type: 'varchar', length: 32, nullable: true, unique: true })
  username?: string | null;

  @Column({ default: 'UTC' })
  timezone: string;

  @Column({ default: false })
  emailVerified: boolean;

  @Column({ default: false })
  phoneVerified: boolean;

  /** После выдачи временного пароля партнёру — обязательная смена в приложении. */
  @Column({ type: 'boolean', default: false })
  mustChangePassword: boolean;

  @Column({ type: 'timestamp', nullable: true })
  lastLogin?: Date;

  @Column({ nullable: true })
  passwordResetCode?: string;

  @Column({ type: 'timestamp', nullable: true })
  passwordResetExpires?: Date;

  /** New login email awaiting OTP confirmation (not applied until verified). */
  @Column({ type: 'varchar', length: 255, nullable: true })
  pendingEmail?: string | null;

  @Column({ type: 'varchar', length: 128, nullable: true })
  emailChangeCode?: string | null;

  @Column({ type: 'timestamp', nullable: true })
  emailChangeExpires?: Date | null;

  /** Pending OAuth link step-up (password or email OTP) before binding provider sub. */
  @Column({ type: 'varchar', length: 128, nullable: true })
  oauthLinkCode?: string | null;

  @Column({ type: 'timestamp', nullable: true })
  oauthLinkExpires?: Date | null;

  @Column({ type: 'varchar', length: 16, nullable: true })
  oauthLinkProvider?: string | null;

  @Column({ type: 'varchar', length: 255, nullable: true })
  oauthLinkSub?: string | null;

  /** Email OTP for account self-deletion when password re-auth is unavailable. */
  @Column({ type: 'varchar', length: 128, nullable: true })
  accountDeleteCode?: string | null;

  @Column({ type: 'timestamp', nullable: true })
  accountDeleteExpires?: Date | null;

  @Column({ default: false })
  shareLogbook: boolean;

  @Column({ name: 'share_location', default: false })
  shareLocation: boolean;

  @Column({ name: 'show_in_friend_search', default: true })
  showInFriendSearch: boolean;

  @Column({ name: 'public_profile', default: false })
  publicProfile: boolean;

  /** Optimistic concurrency for privacy flag patches (column-level settings). */
  @Column({ name: 'privacy_settings_rev', type: 'int', default: 0 })
  privacySettingsRev: number;

  /** Текст «о себе» для карточки инструктора в каталоге (редактирует админ центра). */
  @Column({ type: 'text', nullable: true })
  bio?: string | null;

  /** TOTP secret для входа в веб-админку (не отдавать клиенту). */
  @Column({ type: 'varchar', length: 64, nullable: true })
  adminTotpSecret?: string | null;

  @Column({ type: 'boolean', default: false })
  adminTotpEnabled: boolean;

  /** Apple `sub` из identity token (стабильный идентификатор аккаунта). */
  @Column({ type: 'varchar', length: 255, nullable: true, unique: true })
  appleSub?: string | null;

  /** Google `sub` из verified id_token. */
  @Column({ type: 'varchar', length: 255, nullable: true, unique: true })
  googleSub?: string | null;

  @Column({ type: 'uuid', nullable: true })
  mergedIntoUserId?: string;

  @Column({ type: 'timestamp', nullable: true })
  deletedAt?: Date;

  @CreateDateColumn()
  createdAt: Date;

  @UpdateDateColumn()
  updatedAt: Date;
}
