import {
  BadRequestException,
  HttpException,
  HttpStatus,
  Injectable,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { MoreThan, Repository } from 'typeorm';
import { AdminNotificationCampaignEntity } from './entities/notification-campaign.entity';
import { CreateNotificationCampaignDto } from './dto/create-notification-campaign.dto';
import { AuditLogService } from './audit-log.service';
import { PushService } from '../push/push.service';
import { User } from '../users/entities/user.entity';
import {
  CAMPAIGN_RATE_LIMIT_GLOBAL,
  CAMPAIGN_RATE_LIMIT_PER_ADMIN,
  CAMPAIGN_RATE_LIMIT_WINDOW_MS,
  parseExplicitPushAudience,
  type PushAudienceFilter,
} from './admin-notifications.audience';

@Injectable()
export class AdminNotificationsService {
  constructor(
    @InjectRepository(AdminNotificationCampaignEntity)
    private readonly campaignsRepo: Repository<AdminNotificationCampaignEntity>,
    @InjectRepository(User)
    private readonly usersRepo: Repository<User>,
    private readonly auditLogService: AuditLogService,
    private readonly pushService: PushService,
  ) {}

  list() {
    return this.campaignsRepo.find({ order: { createdAt: 'DESC' }, take: 200 });
  }

  async createCampaign(dto: CreateNotificationCampaignDto, actor: any) {
    if (dto.channel === 'push') {
      await this.assertPushCampaignRateLimit(actor?.adminId ?? null);
    }

    const audienceFilter =
      dto.channel === 'push'
        ? parseExplicitPushAudience(dto.audience)
        : (dto.audience ?? null);

    const row = this.campaignsRepo.create({
      channel: dto.channel,
      title: dto.title,
      body: dto.body,
      audience:
        dto.channel === 'push'
          ? (audienceFilter as unknown as Record<string, unknown>)
          : (dto.audience ?? null),
      status: 'queued',
      createdByAdminId: actor?.adminId ?? null,
      recipientCount: 0,
    });
    const saved = await this.campaignsRepo.save(row);

    if (dto.channel === 'push') {
      const filter = audienceFilter as PushAudienceFilter;
      const users = await this.resolvePushAudience(filter);
      const ids = users.map((u) => u.id);
      if (ids.length === 0) {
        saved.status = 'failed';
        saved.recipientCount = 0;
        await this.campaignsRepo.save(saved);
        throw new BadRequestException(
          'audience matched zero active users; campaign not sent',
        );
      }
      try {
        const delivery = await this.pushService.notifyUsers(
          ids,
          dto.title,
          dto.body,
        );
        saved.recipientCount = delivery.deliveryAttemptCount;
        if (delivery.deliveryAttemptCount <= 0) {
          saved.status = 'failed';
          await this.campaignsRepo.save(saved);
          const why =
            delivery.deviceCount <= 0
              ? 'no registered push devices for matched users'
              : delivery.fcmSkippedNoCreds || delivery.apnsSkippedNoCreds
                ? 'push credentials missing (FCM/APNs skipped)'
                : 'no push deliveries succeeded';
          throw new BadRequestException(
            `push campaign not delivered: ${why}`,
          );
        }
        if (
          delivery.deliveryAttemptCount < delivery.deviceCount ||
          delivery.fcmSkippedNoCreds ||
          delivery.apnsSkippedNoCreds
        ) {
          saved.status = 'partial';
        } else {
          saved.status = 'sent';
        }
        await this.campaignsRepo.save(saved);
      } catch (err) {
        if (saved.status !== 'failed' && saved.status !== 'partial') {
          saved.status = 'failed';
          saved.recipientCount = 0;
          await this.campaignsRepo.save(saved);
        }
        throw err;
      }
    } else {
      // email / sms / in_app have no worker yet — fail closed instead of fake "scheduled".
      saved.status = 'failed';
      await this.campaignsRepo.save(saved);
      throw new BadRequestException(
        `channel "${dto.channel}" is not implemented; use channel "push"`,
      );
    }

    await this.auditLogService.write({
      adminId: actor?.adminId ?? null,
      action: 'admin.notification_campaign.create',
      targetType: 'notification_campaign',
      targetId: saved.id,
      before: null,
      after: {
        channel: saved.channel,
        title: saved.title,
        status: saved.status,
        recipientCount: saved.recipientCount,
        audience: saved.audience,
      },
      reason: dto.reason,
      ip: actor?.ip ?? null,
      device: actor?.userAgent ?? null,
      correlationId: actor?.correlationId ?? null,
    });
    return saved;
  }

  /**
   * Rolling-hour caps: per-admin and global. Count includes queued/sent/failed
   * so failed retries still consume budget (anti spam after validation errors).
   */
  private async assertPushCampaignRateLimit(
    adminId: string | null,
  ): Promise<void> {
    const since = new Date(Date.now() - CAMPAIGN_RATE_LIMIT_WINDOW_MS);
    const globalCount = await this.campaignsRepo.count({
      where: {
        channel: 'push',
        createdAt: MoreThan(since),
      },
    });
    if (globalCount >= CAMPAIGN_RATE_LIMIT_GLOBAL) {
      throw new HttpException(
        `Push campaign rate limit: max ${CAMPAIGN_RATE_LIMIT_GLOBAL} per hour (global)`,
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
    if (adminId) {
      const adminCount = await this.campaignsRepo.count({
        where: {
          channel: 'push',
          createdByAdminId: adminId,
          createdAt: MoreThan(since),
        },
      });
      if (adminCount >= CAMPAIGN_RATE_LIMIT_PER_ADMIN) {
        throw new HttpException(
          `Push campaign rate limit: max ${CAMPAIGN_RATE_LIMIT_PER_ADMIN} per hour per admin`,
          HttpStatus.TOO_MANY_REQUESTS,
        );
      }
    }
  }

  private async resolvePushAudience(
    filter: PushAudienceFilter,
  ): Promise<Array<Pick<User, 'id'>>> {
    const qb = this.usersRepo
      .createQueryBuilder('u')
      .select(['u.id'])
      .where('u.accountStatus = :active', { active: 'active' })
      .take(filter.take);

    if (filter.userIds.length > 0) {
      qb.andWhere('u.id IN (:...ids)', { ids: filter.userIds });
    }
    if (filter.role) {
      qb.andWhere('u.role = :role', { role: filter.role });
    }
    if (filter.countryCode) {
      qb.andWhere('UPPER(u.countryCode) = :cc', { cc: filter.countryCode });
    }

    return qb.getMany();
  }
}
