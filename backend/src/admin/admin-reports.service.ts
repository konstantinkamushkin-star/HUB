import { Injectable, NotFoundException } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { In, Repository } from 'typeorm';
import { AdminReportEntity } from './entities/admin-report.entity';
import { UpdateReportStatusDto } from './dto/update-report-status.dto';
import { AuditLogService } from './audit-log.service';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { DiveSiteEntity } from '../dive-sites/entities/dive-site.entity';
import { FeedPost } from '../feed/entities/feed-post.entity';
import { FeedPostComment } from '../feed/entities/feed-post-comment.entity';
import { DiveLogEntity } from '../dive-logs/entities/dive-log.entity';

@Injectable()
export class AdminReportsService {
  constructor(
    @InjectRepository(AdminReportEntity)
    private readonly reportsRepo: Repository<AdminReportEntity>,
    private readonly auditLogService: AuditLogService,
    @InjectRepository(User)
    private readonly users: Repository<User>,
    @InjectRepository(DiveCenterEntity)
    private readonly centers: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private readonly shops: Repository<ShopEntity>,
    @InjectRepository(DiveSiteEntity)
    private readonly sites: Repository<DiveSiteEntity>,
    @InjectRepository(FeedPost)
    private readonly posts: Repository<FeedPost>,
    @InjectRepository(FeedPostComment)
    private readonly comments: Repository<FeedPostComment>,
    @InjectRepository(DiveLogEntity)
    private readonly logs: Repository<DiveLogEntity>,
  ) {}

  async list(params: { status?: string; priority?: string; targetType?: string; limit?: number }) {
    const qb = this.reportsRepo
      .createQueryBuilder('r')
      .orderBy('r.createdAt', 'DESC')
      .take(Math.min(Math.max(params.limit ?? 100, 1), 500));

    if (params.status) qb.andWhere('r.status = :status', { status: params.status });
    if (params.priority) qb.andWhere('r.priority = :priority', { priority: params.priority });
    if (params.targetType) qb.andWhere('r.targetType = :targetType', { targetType: params.targetType });
    return this.withNames(await qb.getMany());
  }

  private async withNames(rows: AdminReportEntity[]) {
    const ids = (type: string) =>
      [...new Set(rows.filter((row) => row.targetType === type && row.targetId).map((row) => row.targetId))];
    const userIds = [
      ...new Set([
        ...ids('user'),
        ...rows.map((row) => row.reporterUserId).filter((id): id is string => !!id),
      ]),
    ];
    const [users, centers, shops, sites, posts, comments, logs] = await Promise.all([
      userIds.length
        ? this.users.find({
            where: { id: In(userIds) },
            select: { id: true, firstName: true, lastName: true, email: true },
          })
        : [],
      ids('dive_center').length
        ? this.centers.find({ where: { id: In(ids('dive_center')) }, select: { id: true, name: true } })
        : [],
      ids('shop').length
        ? this.shops.find({ where: { id: In(ids('shop')) }, select: { id: true, name: true } })
        : [],
      ids('dive_site').length
        ? this.sites.find({ where: { id: In(ids('dive_site')) }, select: { id: true, name: true } })
        : [],
      ids('feed_post').length
        ? this.posts.find({ where: { id: In(ids('feed_post')) }, select: { id: true, content: true } })
        : [],
      ids('feed_comment').length
        ? this.comments.find({ where: { id: In(ids('feed_comment')) }, select: { id: true, content: true } })
        : [],
      ids('dive_log').length
        ? this.logs.find({
            where: { id: In(ids('dive_log')) },
            select: { id: true, title: true, locationName: true, notes: true },
          })
        : [],
    ]);
    const person = (user: User) =>
      [user.firstName, user.lastName].filter(Boolean).join(' ').trim() || user.email || '';
    const names = new Map<string, string>([
      ...users.map((user) => [`user:${user.id}`, person(user)] as const),
      ...centers.map((row) => [`dive_center:${row.id}`, row.name] as const),
      ...shops.map((row) => [`shop:${row.id}`, row.name] as const),
      ...sites.map((row) => [`dive_site:${row.id}`, row.name] as const),
      ...posts.map((row) => [`feed_post:${row.id}`, (row.content ?? '').trim()] as const),
      ...comments.map((row) => [`feed_comment:${row.id}`, (row.content ?? '').trim()] as const),
      ...logs.map((row) => [
        `dive_log:${row.id}`,
        (row.title || row.locationName || row.notes || '').trim(),
      ] as const),
    ]);
    const reporters = new Map(users.map((user) => [user.id, person(user)] as const));
    return rows.map((row) => ({
      ...row,
      targetName: names.get(`${row.targetType}:${row.targetId}`) || null,
      reporterName: row.reporterUserId ? reporters.get(row.reporterUserId) || null : null,
    }));
  }

  async updateStatus(
    reportId: string,
    dto: UpdateReportStatusDto,
    actor: { adminId?: string; ip?: string; userAgent?: string; correlationId?: string },
  ) {
    const report = await this.reportsRepo.findOne({ where: { id: reportId } });
    if (!report) throw new NotFoundException('Report not found');

    const before = { status: report.status, priority: report.priority, resolution: report.resolution };
    report.status = dto.status;
    if (dto.priority) report.priority = dto.priority;
    if (dto.resolution) report.resolution = dto.resolution;
    report.handledByAdminId = actor.adminId ?? null;
    report.history = [
      ...(report.history ?? []),
      {
        at: new Date().toISOString(),
        adminId: actor.adminId ?? null,
        status: dto.status,
        priority: dto.priority ?? report.priority,
        resolution: dto.resolution ?? null,
      },
    ];

    const saved = await this.reportsRepo.save(report);
    await this.auditLogService.write({
      adminId: actor.adminId ?? null,
      action: 'admin.report.status.update',
      targetType: 'report',
      targetId: reportId,
      before,
      after: { status: saved.status, priority: saved.priority, resolution: saved.resolution },
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
      correlationId: actor.correlationId ?? null,
      reason: dto.resolution ?? null,
    });
    return saved;
  }
}
