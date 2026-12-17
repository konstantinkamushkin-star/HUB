import { Injectable, Logger, NotFoundException } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { UserNotificationEntity } from './entities/user-notification.entity';
import { sanitizeNotificationActionUrl } from './sanitize-notification-action-url';

export type CreateUserNotificationInput = {
  type: string;
  title: string;
  message: string;
  icon?: string | null;
  actionUrl?: string | null;
};

export type NotificationApiItem = {
  id: string;
  type: string;
  title: string;
  message: string;
  icon: string;
  isRead: boolean;
  createdAt: string;
  actionURL: string | null;
};

@Injectable()
export class NotificationsService {
  private readonly logger = new Logger(NotificationsService.name);

  constructor(
    @InjectRepository(UserNotificationEntity)
    private readonly repo: Repository<UserNotificationEntity>,
  ) {}

  /**
   * In-app inbox row. Failures are logged only so core flows (friend request, chat) still succeed.
   */
  async createForUser(
    userId: string,
    payload: CreateUserNotificationInput,
  ): Promise<void> {
    try {
      const type = (payload.type ?? 'system').trim().slice(0, 32) || 'system';
      const title = (payload.title ?? '').trim().slice(0, 255);
      const message = (payload.message ?? '').trim().slice(0, 8000);
      if (!title || !message) {
        return;
      }
      const row = this.repo.create({
        userId,
        type,
        title,
        message,
        icon: payload.icon?.trim()?.slice(0, 64) || 'bell',
        isRead: false,
        // divehub:// only — strip http(s)/custom schemes (inbox phishing).
        actionUrl: sanitizeNotificationActionUrl(payload.actionUrl),
      });
      await this.repo.save(row);
    } catch (e) {
      this.logger.warn(
        `createForUser failed for ${userId}: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
  }

  private toApiItem(row: UserNotificationEntity): NotificationApiItem {
    return {
      id: row.id,
      type: row.type,
      title: row.title,
      message: row.message,
      icon: row.icon?.trim() || 'bell',
      isRead: row.isRead,
      createdAt: row.createdAt.toISOString(),
      // Re-sanitize on read for legacy rows written before the allow-list.
      actionURL: sanitizeNotificationActionUrl(row.actionUrl),
    };
  }

  async listForUser(userId: string): Promise<{
    notifications: NotificationApiItem[];
    unreadTotal: number;
  }> {
    const [rows, unreadTotal] = await Promise.all([
      this.repo.find({
        where: { userId },
        order: { createdAt: 'DESC' },
        take: 200,
      }),
      this.unreadCount(userId),
    ]);
    return {
      notifications: rows.map((r) => this.toApiItem(r)),
      unreadTotal,
    };
  }

  async unreadCount(userId: string): Promise<number> {
    return this.repo.count({ where: { userId, isRead: false } });
  }

  async markAllRead(userId: string): Promise<void> {
    await this.repo.update({ userId }, { isRead: true });
  }

  async markOneRead(userId: string, id: string): Promise<void> {
    const res = await this.repo.update({ id, userId }, { isRead: true });
    if (!res.affected) {
      throw new NotFoundException('Notification not found');
    }
  }

  async deleteForUser(userId: string, id: string): Promise<void> {
    const res = await this.repo.delete({ id, userId });
    if (!res.affected) {
      throw new NotFoundException('Notification not found');
    }
  }
}
