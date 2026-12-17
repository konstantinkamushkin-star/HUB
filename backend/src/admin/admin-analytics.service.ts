import { Injectable } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { In, Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { AdminDashboardService } from './admin-dashboard.service';
import { AdminSupportTicketEntity } from './entities/admin-support-ticket.entity';
import { MarineSpeciesEntity } from './entities/marine-species.entity';
import { AdminCmsPageEntity } from './entities/admin-cms-page.entity';
import { AdminIntegrationEntity } from './entities/admin-integration.entity';
import { AdminSubscriptionPlanEntity } from './entities/admin-subscription-plan.entity';
import { AnalyticsEventEntity } from './entities/analytics-event.entity';
import { AUTH_FAILURE_EVENT } from '../analytics/analytics.constants';

function toInt(value: string | number | null | undefined): number {
  const n = typeof value === 'number' ? value : parseInt(String(value ?? '0'), 10);
  return Number.isFinite(n) ? n : 0;
}

export type AuthFailureBreakdownRow = {
  action: string;
  reason: string;
  last24h: number;
  last7d: number;
  last30d: number;
};

@Injectable()
export class AdminAnalyticsService {
  constructor(
    private readonly dashboard: AdminDashboardService,
    @InjectRepository(User)
    private readonly usersRepo: Repository<User>,
    @InjectRepository(AnalyticsEventEntity)
    private readonly analyticsEventsRepo: Repository<AnalyticsEventEntity>,
    @InjectRepository(AdminSupportTicketEntity)
    private readonly ticketsRepo: Repository<AdminSupportTicketEntity>,
    @InjectRepository(MarineSpeciesEntity)
    private readonly marineRepo: Repository<MarineSpeciesEntity>,
    @InjectRepository(AdminCmsPageEntity)
    private readonly cmsRepo: Repository<AdminCmsPageEntity>,
    @InjectRepository(AdminIntegrationEntity)
    private readonly intRepo: Repository<AdminIntegrationEntity>,
    @InjectRepository(AdminSubscriptionPlanEntity)
    private readonly plansRepo: Repository<AdminSubscriptionPlanEntity>,
  ) {}

  async listStoredEvents(params: { limit?: number; offset?: number; name?: string }) {
    const limit = Math.min(Math.max(params.limit ?? 50, 1), 200);
    const offset = Math.max(params.offset ?? 0, 0);
    const qb = this.analyticsEventsRepo
      .createQueryBuilder('e')
      .orderBy('e.createdAt', 'DESC')
      .skip(offset)
      .take(limit);
    if (params.name?.trim()) {
      qb.andWhere('e.name = :name', { name: params.name.trim() });
    }
    const [items, total] = await qb.getManyAndCount();
    return { items, total, limit, offset };
  }

  async authFailures() {
    const now = Date.now();
    const d1 = new Date(now - 24 * 60 * 60 * 1000);
    const d7 = new Date(now - 7 * 24 * 60 * 60 * 1000);
    const d30 = new Date(now - 30 * 24 * 60 * 60 * 1000);

    const rows = await this.analyticsEventsRepo
      .createQueryBuilder('e')
      .select(`COALESCE(e.properties->>'action', 'unknown')`, 'action')
      .addSelect(`COALESCE(e.properties->>'reason', 'unknown')`, 'reason')
      .addSelect(`COUNT(*) FILTER (WHERE e.created_at > :d1)`, 'last24h')
      .addSelect(`COUNT(*) FILTER (WHERE e.created_at > :d7)`, 'last7d')
      .addSelect(`COUNT(*) FILTER (WHERE e.created_at > :d30)`, 'last30d')
      .where('e.name = :name', { name: AUTH_FAILURE_EVENT })
      .andWhere('e.createdAt > :d30', { d30 })
      .setParameters({ d1, d7, d30, name: AUTH_FAILURE_EVENT })
      .groupBy(`COALESCE(e.properties->>'action', 'unknown')`)
      .addGroupBy(`COALESCE(e.properties->>'reason', 'unknown')`)
      .getRawMany<{
        action: string;
        reason: string;
        last24h: string;
        last7d: string;
        last30d: string;
      }>();

    const breakdown: AuthFailureBreakdownRow[] = rows.map((r) => ({
      action: r.action || 'unknown',
      reason: r.reason || 'unknown',
      last24h: toInt(r.last24h),
      last7d: toInt(r.last7d),
      last30d: toInt(r.last30d),
    }));

    const sum = (key: keyof Pick<AuthFailureBreakdownRow, 'last24h' | 'last7d' | 'last30d'>) =>
      breakdown.reduce((acc, row) => acc + row[key], 0);

    const byReasonMap = new Map<string, AuthFailureBreakdownRow>();
    const byActionMap = new Map<string, AuthFailureBreakdownRow>();
    for (const row of breakdown) {
      const reason = byReasonMap.get(row.reason) ?? {
        action: 'all',
        reason: row.reason,
        last24h: 0,
        last7d: 0,
        last30d: 0,
      };
      reason.last24h += row.last24h;
      reason.last7d += row.last7d;
      reason.last30d += row.last30d;
      byReasonMap.set(row.reason, reason);

      const action = byActionMap.get(row.action) ?? {
        action: row.action,
        reason: 'all',
        last24h: 0,
        last7d: 0,
        last30d: 0,
      };
      action.last24h += row.last24h;
      action.last7d += row.last7d;
      action.last30d += row.last30d;
      byActionMap.set(row.action, action);
    }

    const sortBy30d = (a: AuthFailureBreakdownRow, b: AuthFailureBreakdownRow) =>
      b.last30d - a.last30d || b.last24h - a.last24h;

    return {
      generatedAt: new Date().toISOString(),
      totals: {
        last24h: sum('last24h'),
        last7d: sum('last7d'),
        last30d: sum('last30d'),
      },
      byReason: [...byReasonMap.values()].sort(sortBy30d).map((r) => ({
        reason: r.reason,
        last24h: r.last24h,
        last7d: r.last7d,
        last30d: r.last30d,
      })),
      byAction: [...byActionMap.values()].sort(sortBy30d).map((r) => ({
        action: r.action,
        last24h: r.last24h,
        last7d: r.last7d,
        last30d: r.last30d,
      })),
      byActionAndReason: breakdown,
    };
  }

  async summary() {
    const [
      overview,
      authFailures,
      ticketsOpen,
      marineSpeciesTotal,
      cmsPublished,
      integrationsEnabled,
      plansActive,
      tierRows,
    ] = await Promise.all([
      this.dashboard.getOverview(),
      this.authFailures(),
      this.ticketsRepo.count({
        where: {
          status: In(['open', 'pending', 'in_progress']),
        },
      }),
      this.marineRepo.count(),
      this.cmsRepo.count({ where: { status: 'published' } }),
      this.intRepo.count({ where: { enabled: true } }),
      this.plansRepo.count({ where: { active: true } }),
      this.usersRepo
        .createQueryBuilder('u')
        .select('COALESCE(u.subscriptionTier, \'\')', 'tier')
        .addSelect('COUNT(*)', 'count')
        .groupBy('u.subscriptionTier')
        .getRawMany<{ tier: string; count: string }>(),
    ]);

    return {
      generatedAt: new Date().toISOString(),
      overview,
      authFailures,
      tzModules: {
        supportTicketsOpen: ticketsOpen,
        marineSpeciesTotal,
        cmsPagesPublished: cmsPublished,
        integrationsEnabled,
        subscriptionPlansActive: plansActive,
      },
      usersBySubscriptionTier: tierRows.map((r) => ({
        tier: r.tier || '(none)',
        count: parseInt(r.count, 10),
      })),
    };
  }
}
