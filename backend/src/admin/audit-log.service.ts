import { Injectable } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { In, Repository } from 'typeorm';
import { AdminAuditLogEntity } from './entities/audit-log.entity';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { DiveSiteEntity } from '../dive-sites/entities/dive-site.entity';

export type AuditLogWriteInput = {
  adminId?: string | null;
  action: string;
  targetType?: string | null;
  targetId?: string | null;
  before?: Record<string, unknown> | null;
  after?: Record<string, unknown> | null;
  ip?: string | null;
  device?: string | null;
  outcome?: string;
  reason?: string | null;
  correlationId?: string | null;
};

@Injectable()
export class AuditLogService {
  constructor(
    @InjectRepository(AdminAuditLogEntity)
    private readonly auditLogRepo: Repository<AdminAuditLogEntity>,
    @InjectRepository(User)
    private readonly users: Repository<User>,
    @InjectRepository(DiveCenterEntity)
    private readonly centers: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private readonly shops: Repository<ShopEntity>,
    @InjectRepository(DiveSiteEntity)
    private readonly sites: Repository<DiveSiteEntity>,
  ) {}

  async write(input: AuditLogWriteInput) {
    const row = this.auditLogRepo.create({
      adminId: input.adminId ?? null,
      action: input.action,
      targetType: input.targetType ?? null,
      targetId: input.targetId ?? null,
      before: input.before ?? null,
      after: input.after ?? null,
      ip: input.ip ?? null,
      device: input.device ?? null,
      outcome: input.outcome ?? 'success',
      reason: input.reason ?? null,
      correlationId: input.correlationId ?? null,
    });
    return this.auditLogRepo.save(row);
  }

  async list(params: {
    adminId?: string;
    action?: string;
    targetType?: string;
    targetId?: string;
    limit?: number;
  }) {
    const qb = this.auditLogRepo
      .createQueryBuilder('l')
      .orderBy('l.createdAt', 'DESC')
      .take(Math.min(Math.max(params.limit ?? 100, 1), 500));

    if (params.adminId) qb.andWhere('l.adminId = :adminId', { adminId: params.adminId });
    if (params.action) qb.andWhere('l.action = :action', { action: params.action });
    if (params.targetType) qb.andWhere('l.targetType = :targetType', { targetType: params.targetType });
    if (params.targetId) qb.andWhere('l.targetId = :targetId', { targetId: params.targetId });

    const rows = await qb.getMany();
    return this.attachNames(rows);
  }

  private async attachNames(rows: AdminAuditLogEntity[]) {
    const idsOf = (type: string) =>
      [...new Set(rows.filter((row) => row.targetType === type && row.targetId).map((row) => row.targetId as string))];
    const userIds = [
      ...new Set([
        ...rows.map((row) => row.adminId).filter((id): id is string => !!id),
        ...idsOf('user'),
      ]),
    ];
    const [users, centers, shops, sites] = await Promise.all([
      userIds.length
        ? this.users.find({
            where: { id: In(userIds) },
            select: { id: true, firstName: true, lastName: true, email: true },
          })
        : [],
      this.namedRows(this.centers, idsOf('dive_center')),
      this.namedRows(this.shops, idsOf('shop')),
      this.namedRows(this.sites, idsOf('dive_site')),
    ]);
    const userNames = new Map(
      users.map((user) => {
        const name = [user.firstName, user.lastName].filter(Boolean).join(' ').trim();
        return [user.id, name || user.email] as const;
      }),
    );
    const targetNames = new Map<string, string>([
      ...centers.map((row) => [`dive_center:${row.id}`, row.name] as const),
      ...shops.map((row) => [`shop:${row.id}`, row.name] as const),
      ...sites.map((row) => [`dive_site:${row.id}`, row.name] as const),
      ...users.map((user) => [`user:${user.id}`, userNames.get(user.id) ?? ''] as const),
    ]);
    return rows.map((row) => ({
      ...row,
      adminName: row.adminId ? (userNames.get(row.adminId) ?? null) : null,
      targetName:
        row.targetType && row.targetId
          ? (targetNames.get(`${row.targetType}:${row.targetId}`) || null)
          : null,
    }));
  }

  private async namedRows(
    repo: Repository<{ id: string; name: string }>,
    ids: string[],
  ) {
    if (ids.length === 0) return [];
    return repo.find({
      where: { id: In(ids) },
      select: { id: true, name: true },
    });
  }
}
