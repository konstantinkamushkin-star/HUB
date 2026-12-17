import {
  DataSource,
  EntitySubscriberInterface,
  InsertEvent,
  LoadEvent,
  UpdateEvent,
} from 'typeorm';
import { Injectable, Logger, OnModuleInit } from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { User } from '../users/entities/user.entity';
import { RuAccountService } from './ru-account.service';
import {
  RU_PII_KEYS,
  RU_RESTORE,
  applyPiiPayload,
  blankPii,
  ensureUserId,
  hasAccountPii,
  piiPayloadFromUser,
  storesAccountInRussia,
} from './ru-account.policy';

@Injectable()
export class RuUserPiiSubscriber
  implements EntitySubscriberInterface<User>, OnModuleInit
{
  private readonly logger = new Logger(RuUserPiiSubscriber.name);

  constructor(
    @InjectDataSource() private readonly dataSource: DataSource,
    private readonly ruAccounts: RuAccountService,
  ) {}

  onModuleInit(): void {
    const already = this.dataSource.subscribers.includes(this);
    if (!already) this.dataSource.subscribers.push(this);
  }

  listenTo() {
    return User;
  }

  async afterLoad(user: User, _event?: LoadEvent<User>): Promise<void> {
    if (!this.ruAccounts.enabled) return;
    await this.ruAccounts.hydrate(user);
  }

  async beforeInsert(event: InsertEvent<User>): Promise<void> {
    await this.route(event.entity);
  }

  async beforeUpdate(event: UpdateEvent<User>): Promise<void> {
    if (event.entity) await this.route(event.entity as User);
  }

  afterInsert(event: InsertEvent<User>): void {
    this.restore(event.entity);
  }

  afterUpdate(event: UpdateEvent<User>): void {
    if (event.entity) this.restore(event.entity as User);
  }

  private async route(user: User): Promise<void> {
    if (!this.ruAccounts.enabled || !user) return;
    if (storesAccountInRussia(user)) {
      const alreadyRu = (user.dataRegion ?? '').trim().toLowerCase() === 'ru';
      // New intl-looking rows without identity wait; already-RU rows always vault.
      if (!hasAccountPii(user) && !alreadyRu) return;

      const userId = ensureUserId(user);
      const existing = (await this.ruAccounts.getPayload(userId)) ?? {};
      const incoming = piiPayloadFromUser(user);
      const payload: Record<string, unknown> = { ...existing };
      for (const key of RU_PII_KEYS) {
        const value = incoming[key];
        // Merge: keep vault value when the in-memory entity field is null/undefined
        // (partial loads must not wipe password/OTP). Explicit non-null writes win.
        if (value !== null && value !== undefined) {
          payload[key] = value;
        } else if (!(key in payload)) {
          payload[key] = null;
        }
      }
      await this.ruAccounts.upsert(userId, payload);
      (user as User & { [RU_RESTORE]?: Record<string, unknown> })[RU_RESTORE] =
        payload;
      user.dataRegion = 'ru';
      blankPii(user);
      return;
    }
    if (user.dataRegion === 'ru' && hasAccountPii(user) && user.id) {
      await this.ruAccounts.delete(user.id);
      user.dataRegion = 'intl';
      this.logger.log(`Moved account ${user.id} off the RU vault`);
    }
  }

  private restore(user: User): void {
    const payload = (user as User & { [RU_RESTORE]?: Record<string, unknown> })[
      RU_RESTORE
    ];
    if (!payload) return;
    applyPiiPayload(user, payload);
  }
}
