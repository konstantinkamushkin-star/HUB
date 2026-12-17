import {
  ConflictException,
  Injectable,
  Logger,
  ServiceUnavailableException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import * as bcrypt from 'bcryptjs';
import { randomBytes } from 'crypto';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { MailService } from '../mail/mail.service';
import { RuAccountService } from '../ru-accounts/ru-account.service';

function randomPartnerPassword(): string {
  // URL-safe random secret; partner must change on first login (mustChangePassword).
  return randomBytes(24).toString('base64url');
}

@Injectable()
export class PartnerAccountService {
  private readonly logger = new Logger(PartnerAccountService.name);

  constructor(
    @InjectRepository(User)
    private readonly usersRepo: Repository<User>,
    @InjectRepository(DiveCenterEntity)
    private readonly centersRepo: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private readonly shopsRepo: Repository<ShopEntity>,
    private readonly mail: MailService,
    private readonly ruAccounts: RuAccountService,
  ) {}

  /**
   * После verified: создать/обновить пользователя, привязать к центру/магазину, отправить пароль на contactEmail.
   * Роль: DIVE_CENTER_ADMIN для дайв-центра, SHOP_ADMIN для магазина.
   */
  async provisionPartnerLogin(params: {
    targetType: string;
    targetId: string;
    documents: Record<string, unknown> | null;
  }): Promise<void> {
    if (params.targetType !== 'dive_center' && params.targetType !== 'shop') {
      return;
    }

    const doc = params.documents ?? {};
    const emailRaw = doc['contactEmail'];
    const email =
      typeof emailRaw === 'string' ? emailRaw.trim().toLowerCase() : '';
    if (!email || !email.includes('@')) {
      this.logger.warn(
        `Partner verify: нет contactEmail в documents, аккаунт не создан (target=${params.targetType}/${params.targetId})`,
      );
      return;
    }

    const nameRaw = typeof doc['name'] === 'string' ? doc['name'].trim() : 'Партнёр';
    const parts = nameRaw.split(/\s+/).filter(Boolean);
    const firstName = (parts[0] ?? 'Dive').slice(0, 100);
    const lastName =
      parts.length > 1 ? parts.slice(1).join(' ').slice(0, 100) : 'Center';

    const partnerRole =
      params.targetType === 'shop' ? 'SHOP_ADMIN' : 'DIVE_CENTER_ADMIN';

    let user = await this.ruAccounts.findUserByEmail(email);
    let createdNew = false;
    let plain: string | null = null;

    if (user) {
      // Never overwrite an existing account's password/role — that is takeover.
      const existingRole = (user.role ?? '').toUpperCase();
      const alreadyPartner =
        existingRole === partnerRole ||
        existingRole === 'DIVE_CENTER_ADMIN' ||
        existingRole === 'SHOP_ADMIN' ||
        existingRole === 'SUPER_ADMIN' ||
        existingRole === 'ADMIN';
      if (!alreadyPartner) {
        throw new ConflictException(
          `contactEmail ${email} already belongs to an existing user; refuse password/role overwrite`,
        );
      }
      // Existing partner/admin: bind ownership only, do not rotate credentials.
    } else {
      // New partner needs a welcome email with the temp password — refuse if SMTP cannot send.
      if (!this.mail.isSmtpConfigured()) {
        throw new ServiceUnavailableException(
          'Cannot create partner login: SMTP is not configured; credentials would not be delivered',
        );
      }
      plain = randomPartnerPassword();
      const hash = await bcrypt.hash(plain, 10);
      user = await this.usersRepo.save(
        this.usersRepo.create({
          email,
          password: hash,
          firstName,
          lastName,
          role: partnerRole,
          mustChangePassword: true,
          emailVerified: true,
        }),
      );
      createdNew = true;
    }

    // Never steal an already-owned listing — a forged claim + admin verify
    // must not overwrite a different owner's owner_id.
    if (params.targetType === 'dive_center') {
      const center = await this.centersRepo.findOne({
        where: { id: params.targetId },
      });
      if (!center) {
        throw new ConflictException(
          `Dive center ${params.targetId} not found during partner provision`,
        );
      }
      const priorOwner = center.owner_id?.trim() || null;
      if (priorOwner && priorOwner !== user.id) {
        throw new ConflictException(
          `Dive center already has a different owner; refuse ownership overwrite`,
        );
      }
      if (!priorOwner) {
        await this.centersRepo.update(
          { id: params.targetId },
          { owner_id: user.id },
        );
      }
    } else {
      const shop = await this.shopsRepo.findOne({
        where: { id: params.targetId },
      });
      if (!shop) {
        throw new ConflictException(
          `Shop ${params.targetId} not found during partner provision`,
        );
      }
      const priorOwner = shop.owner_id?.trim() || null;
      if (priorOwner && priorOwner !== user.id) {
        throw new ConflictException(
          `Shop already has a different owner; refuse ownership overwrite`,
        );
      }
      if (!priorOwner) {
        await this.shopsRepo.update(
          { id: params.targetId },
          { owner_id: user.id },
        );
      }
    }

    if (!createdNew || !plain) {
      return;
    }

    try {
      await this.mail.sendPartnerWelcome({
        to: email,
        temporaryPassword: plain,
        businessName: nameRaw,
      });
    } catch (e) {
      this.logger.error(
        `Не удалось отправить письмо партнёру ${email}: ${e instanceof Error ? e.message : e}`,
      );
      throw new ServiceUnavailableException(
        'Partner account created but welcome email failed; credentials not delivered',
      );
    }
  }
}
