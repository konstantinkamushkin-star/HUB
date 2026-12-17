import {
  ForbiddenException,
  Injectable,
  NotFoundException,
  ServiceUnavailableException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { AdminSupportTicketEntity } from './entities/admin-support-ticket.entity';
import { CreateSupportTicketDto, UpdateSupportTicketDto } from './dto/support-ticket.dto';
import { AuditLogService } from './audit-log.service';
import { ChatService } from '../chat/chat.service';

@Injectable()
export class AdminSupportTicketsService {
  constructor(
    @InjectRepository(AdminSupportTicketEntity)
    private readonly repo: Repository<AdminSupportTicketEntity>,
    private readonly audit: AuditLogService,
    private readonly chatService: ChatService,
  ) {}

  async list(params: {
    limit?: number;
    offset?: number;
    status?: string;
    priority?: string;
    assignedAdminId?: string;
    category?: string;
  }) {
    const limit = Math.min(Math.max(params.limit ?? 50, 1), 200);
    const offset = Math.max(params.offset ?? 0, 0);
    const qb = this.repo.createQueryBuilder('t').orderBy('t.createdAt', 'DESC').skip(offset).take(limit);
    if (params.status) qb.andWhere('t.status = :st', { st: params.status });
    if (params.priority) qb.andWhere('t.priority = :pr', { pr: params.priority });
    if (params.assignedAdminId) {
      qb.andWhere('t.assignedAdminId = :aid', { aid: params.assignedAdminId });
    }
    if (params.category) {
      qb.andWhere('t.category = :cat', { cat: params.category });
    }
    const [items, total] = await qb.getManyAndCount();
    return { items, total, limit, offset };
  }

  async getOne(id: string) {
    const row = await this.repo.findOne({ where: { id } });
    if (!row) throw new NotFoundException('Ticket not found');
    return row;
  }

  async create(
    dto: CreateSupportTicketDto,
    actor: { adminId?: string; ip?: string; userAgent?: string },
  ) {
    const row = this.repo.create({
      reporterUserId: dto.reporterUserId ?? null,
      reporterEmail: dto.reporterEmail ?? null,
      subject: dto.subject,
      body: dto.body,
      priority: dto.priority ?? 'normal',
      status: 'open',
      category: dto.category ?? 'other',
      conversationId: dto.conversationId ?? null,
      metadata: dto.metadata ?? null,
    });
    const saved = await this.repo.save(row);
    await this.audit.write({
      adminId: actor.adminId ?? null,
      action: 'admin.support_ticket.create',
      targetType: 'support_ticket',
      targetId: saved.id,
      after: { subject: saved.subject },
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
    });
    return saved;
  }

  async update(
    id: string,
    dto: UpdateSupportTicketDto,
    actor: { adminId?: string; ip?: string; userAgent?: string },
  ) {
    const row = await this.repo.findOne({ where: { id } });
    if (!row) throw new NotFoundException('Ticket not found');
    const before = { ...row };
    if (dto.status !== undefined) row.status = dto.status;
    if (dto.priority !== undefined) row.priority = dto.priority;
    if (dto.assignedAdminId !== undefined) row.assignedAdminId = dto.assignedAdminId;
    if (dto.resolutionNote !== undefined) row.resolutionNote = dto.resolutionNote;
    const saved = await this.repo.save(row);
    await this.audit.write({
      adminId: actor.adminId ?? null,
      action: 'admin.support_ticket.update',
      targetType: 'support_ticket',
      targetId: id,
      before: before as unknown as Record<string, unknown>,
      after: saved as unknown as Record<string, unknown>,
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
    });
    return saved;
  }

  /**
   * Для админ-панели: открыть/создать тред чата по тикету и добавить текущего админа.
   * Пользователь увидит ответ в приложении как DiveHub Support.
   */
  async getSupportChatForAdmin(
    ticketId: string,
    panelAdminUserId: string,
  ): Promise<{
    conversationId: string | null;
    deepLink: string | null;
    reporterEmail: string | null;
    canChat: boolean;
    reason?: string;
  }> {
    const ticket = await this.repo.findOne({ where: { id: ticketId } });
    if (!ticket) throw new NotFoundException('Ticket not found');

    let conversationId = ticket.conversationId;

    if (!conversationId && ticket.reporterUserId) {
      const topicId = ticket.id;
      const title = ticket.subject?.trim() || 'Обращение в поддержку';
      const created = await this.chatService.ensureAppSupportTopicThread(
        ticket.reporterUserId,
        topicId,
        title,
      );
      if (!created) {
        throw new ServiceUnavailableException(
          'Не удалось создать чат. Задайте DIVE_SITE_SUPPORT_ADMIN_USER_ID или убедитесь, что есть ADMIN/SUPER_ADMIN.',
        );
      }
      conversationId = created;
      ticket.conversationId = created;
      await this.repo.save(ticket);
      await this.audit.write({
        adminId: panelAdminUserId,
        action: 'admin.support_ticket.link_chat',
        targetType: 'support_ticket',
        targetId: ticket.id,
        after: { conversationId: created },
        ip: null,
        device: null,
      });
    }

    if (conversationId) {
      await this.chatService.ensureContributionSupportPanelAdmin(
        conversationId,
        panelAdminUserId,
      );
      return {
        conversationId,
        deepLink: `divehub://chat?conversationId=${conversationId}`,
        reporterEmail: ticket.reporterEmail,
        canChat: true,
      };
    }

    return {
      conversationId: null,
      deepLink: null,
      reporterEmail: ticket.reporterEmail,
      canChat: false,
      reason: ticket.reporterEmail
        ? 'У тикета нет пользователя в приложении — ответьте по email.'
        : 'Нет ни conversationId, ни пользователя, ни email — ответить некуда.',
    };
  }

  /**
   * Ticket from mobile/web app (authenticated user).
   */
  async createFromAppUser(
    userId: string,
    email: string | null | undefined,
    dto: {
      subject: string;
      body: string;
      category?: string;
      conversationId?: string;
      metadata?: Record<string, unknown> | null;
    },
  ) {
    let conversationId: string | null = null;
    if (dto.conversationId) {
      // Refuse binding arbitrary threads (admin panel would join staff into them).
      const ok = await this.chatService.assertUserOwnsSupportConversation(
        userId,
        dto.conversationId,
      );
      if (!ok) {
        throw new ForbiddenException(
          'conversationId is not your support conversation',
        );
      }
      conversationId = dto.conversationId;
    }

    const row = this.repo.create({
      reporterUserId: userId,
      reporterEmail: email ?? null,
      subject: dto.subject.trim(),
      body: dto.body.trim(),
      category: dto.category ?? 'other',
      conversationId,
      metadata: dto.metadata ?? null,
      priority: 'normal',
      status: 'open',
    });
    const saved = await this.repo.save(row);
    await this.audit.write({
      adminId: null,
      action: 'support_ticket.user_create',
      targetType: 'support_ticket',
      targetId: saved.id,
      after: { subject: saved.subject, category: saved.category },
      ip: null,
      device: null,
    });
    return { success: true, data: saved };
  }
}
