import { Inject, Injectable, Logger } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { RuAccountPiiRow } from './ru-account-pii.row';
import {
  applyPiiPayload,
  ruVaultEmail,
  type RuPiiKey,
} from './ru-account.policy';

export const RU_PII_REPO = 'RU_PII_REPO';

@Injectable()
export class RuAccountService {
  private readonly logger = new Logger(RuAccountService.name);

  constructor(
    @Inject(RU_PII_REPO)
    private readonly pii: Repository<RuAccountPiiRow> | null,
    @InjectRepository(User)
    private readonly users: Repository<User>,
  ) {}

  get enabled(): boolean {
    return this.pii != null;
  }

  async upsert(userId: string, payload: Record<string, unknown>): Promise<void> {
    if (!this.pii) return;
    const existing = await this.pii.findOne({ where: { id: userId } });
    const row = existing ?? this.pii.create({ id: userId });
    row.email = ruVaultEmail(userId, payload);
    row.username = this.optionalIndex(payload.username);
    row.appleSub = this.optionalIndex(payload.appleSub);
    row.googleSub = this.optionalIndex(payload.googleSub);
    row.phone = this.optionalIndex(payload.phone);
    row.payload = payload;
    await this.pii.save(row);
  }

  async delete(userId: string): Promise<void> {
    if (!this.pii) return;
    await this.pii.delete({ id: userId });
  }

  /** Lightweight probe for /api/health when RU_DB_HOST is set. */
  async ping(): Promise<void> {
    if (!this.pii) {
      throw new Error('RU PII repository is not configured');
    }
    await this.pii.query('SELECT 1');
  }

  /** Vault payload for GDPR export / delete re-auth (null if disabled or missing). */
  async getPayload(userId: string): Promise<Record<string, unknown> | null> {
    if (!this.pii) return null;
    const row = await this.pii.findOne({ where: { id: userId } });
    return row?.payload ?? null;
  }

  async hydrate(user: User): Promise<void> {
    // Vault is source of truth for RU accounts — always overlay when enabled.
    if (!this.pii || user.dataRegion !== 'ru') return;
    const row = await this.pii.findOne({ where: { id: user.id } });
    if (!row) {
      this.logger.warn(`RU account row missing for user ${user.id}`);
      return;
    }
    applyPiiPayload(user, row.payload);
  }

  async findUserByEmail(email: string): Promise<User | null> {
    const normalized = email.trim().toLowerCase();
    if (!normalized) return null;
    const local = await this.users.findOne({ where: { email: normalized } });
    if (local) return local;
    if (!this.pii) return null;
    const row = await this.pii.findOne({ where: { email: normalized } });
    if (!row) return null;
    return this.users.findOne({ where: { id: row.id } });
  }

  async findUserByOAuthSub(
    provider: 'apple' | 'google',
    sub: string,
  ): Promise<User | null> {
    if (!this.pii || !sub) return null;
    const row = await this.pii.findOne({
      where: provider === 'apple' ? { appleSub: sub } : { googleSub: sub },
    });
    if (!row) return null;
    return this.users.findOne({ where: { id: row.id } });
  }

  async isUsernameTaken(username: string, exceptUserId?: string): Promise<boolean> {
    if (!this.pii || !username) return false;
    const row = await this.pii.findOne({ where: { username } });
    return !!row && row.id !== exceptUserId;
  }

  async searchIdsByName(pattern: string): Promise<string[]> {
    if (!this.pii || !pattern) return [];
    const rows: Array<{ id: string }> = await this.pii.query(
      `SELECT id FROM ru_account_pii
       WHERE LOWER(COALESCE(payload->>'firstName', '')) LIKE LOWER($1)
          OR LOWER(COALESCE(payload->>'lastName', '')) LIKE LOWER($1)
          OR LOWER(TRIM(CONCAT(COALESCE(payload->>'firstName', ''), ' ', COALESCE(payload->>'lastName', '')))) LIKE LOWER($1)
       LIMIT 50`,
      [pattern],
    );
    return rows.map((row) => row.id);
  }

  async patchAvatar(userId: string, avatarUrl: string): Promise<void> {
    await this.patchPayload(userId, { avatarUrl });
  }

  /**
   * Persist avatar without leaking RU PII onto NL via QueryBuilder/`repository.update`
   * (those bypass RuUserPiiSubscriber). RU rows keep a null avatar on NL; vault holds the URL.
   */
  nlAvatarColumnValue(user: { dataRegion?: string | null }, avatarUrl: string): string | null {
    if (this.enabled && (user.dataRegion ?? '').trim().toLowerCase() === 'ru') {
      return null;
    }
    return avatarUrl;
  }

  private async patchPayload(
    userId: string,
    patch: Partial<Record<RuPiiKey, unknown>>,
  ): Promise<void> {
    if (!this.pii) return;
    const row = await this.pii.findOne({ where: { id: userId } });
    if (!row) return;
    row.payload = { ...row.payload, ...patch };
    if ('username' in patch) row.username = this.optionalIndex(patch.username);
    await this.pii.save(row);
  }

  private optionalIndex(value: unknown): string | null {
    if (typeof value !== 'string') return null;
    const trimmed = value.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
}
