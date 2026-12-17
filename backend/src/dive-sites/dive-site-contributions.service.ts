import {
  BadRequestException,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { DataSource, EntityManager, Repository } from 'typeorm';
import { DiveSiteContributionEntity } from './entities/dive-site-contribution.entity';
import { DiveSiteEntity } from './entities/dive-site.entity';
import {
  CreateDiveSiteContributionDto,
  CreateDiveSiteContributionTypeDto,
} from './dto/create-dive-site-contribution.dto';
import { DiveSiteStatus } from '../common/statuses';
import { ChatService } from '../chat/chat.service';
import { NotificationsService } from '../notifications/notifications.service';
import { PushService } from '../push/push.service';
import { MediaService } from '../media/media.service';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { withFreshPrivateMediaSignature } from '../media/media-signed-url.util';
const PATCH_KEYS = new Set([
  'name',
  'description',
  'localized_name',
  'localized_description',
  'country',
  'region',
  'address',
  'site_types',
  'difficulty_level',
  'depth_min',
  'depth_max',
  'water_temp_min',
  'water_temp_max',
  'seasonality',
  'access_type',
  'price_from',
  'marine_life',
  'photo_urls',
  'video_urls',
  'ai_summary',
]);

export type DiveSiteContributionMineStats = {
  total: number;
  pending: number;
  approved: number;
  rejected: number;
  newSite: number;
  correction: number;
};

export type DiveSiteContributionSubmitterStatsRow = {
  userId: string;
  email: string | null;
  total: number;
  pending: number;
  approved: number;
  rejected: number;
  newSite: number;
  correction: number;
};

@Injectable()
export class DiveSiteContributionsService {
  private readonly logger = new Logger(DiveSiteContributionsService.name);

  constructor(
    @InjectRepository(DiveSiteContributionEntity)
    private readonly contributionRepo: Repository<DiveSiteContributionEntity>,
    @InjectRepository(DiveSiteEntity)
    private readonly diveSiteRepo: Repository<DiveSiteEntity>,
    private readonly dataSource: DataSource,
    private readonly chatService: ChatService,
    private readonly notificationsService: NotificationsService,
    private readonly pushService: PushService,
    private readonly mediaService: MediaService,
    private readonly configService: ConfigService,
  ) {}

  private mediaSecret(): string {
    return resolveJwtSecret(this.configService);
  }

  /** Keep pending contribution photos private; re-sign uid-bound for owner GET. */
  private signProposedMediaUrls(
    proposed: Record<string, unknown>,
    submitterUserId: string,
  ): Record<string, unknown> {
    const next = { ...proposed };
    for (const key of ['photo_urls', 'video_urls'] as const) {
      const raw = next[key];
      if (!Array.isArray(raw)) continue;
      next[key] = raw.map((u) =>
        withFreshPrivateMediaSignature(String(u), this.mediaSecret(), {
          ownerUserId: submitterUserId,
        }),
      );
    }
    return next;
  }

  private withSignedProposed(
    row: DiveSiteContributionEntity,
  ): DiveSiteContributionEntity {
    const proposed = row.proposed_data ?? {};
    return Object.assign(row, {
      proposed_data: this.signProposedMediaUrls(
        proposed as Record<string, unknown>,
        row.submitter_user_id,
      ),
    });
  }

  private async privatizeProposedMediaUrls(
    proposed: Record<string, unknown>,
    submitterUserId: string,
  ): Promise<Record<string, unknown>> {
    const next = { ...proposed };
    for (const key of ['photo_urls', 'video_urls'] as const) {
      const raw = next[key];
      if (!Array.isArray(raw)) continue;
      next[key] = await Promise.all(
        raw.map(async (u) => {
          // Keep ?exp=&sig=&uid= for ownership proof; store canonical after assert.
          const rawUrl = String(u ?? '').trim();
          return this.mediaService.assertContributionPrivateMediaUrl(
            rawUrl,
            submitterUserId,
          );
        }),
      );
    }
    return next;
  }

  /** Before publishing onto dive_sites, copy private media into the public tree. */
  private async publishProposedMediaUrls(
    proposed: Record<string, unknown>,
  ): Promise<Record<string, unknown>> {
    const next = { ...proposed };
    for (const key of ['photo_urls', 'video_urls'] as const) {
      const raw = next[key];
      if (!Array.isArray(raw)) continue;
      next[key] = await Promise.all(
        raw.map(async (u) => {
          const published =
            await this.mediaService.publishPrivateUserMediaToPublic(String(u));
          return published ?? String(u);
        }),
      );
    }
    return next;
  }

  async create(
    userId: string,
    dto: CreateDiveSiteContributionDto,
  ): Promise<DiveSiteContributionEntity> {
    let proposed = dto.proposedData ?? {};
    if (dto.type === CreateDiveSiteContributionTypeDto.correction) {
      if (!dto.diveSiteId) {
        throw new BadRequestException('diveSiteId is required for corrections');
      }
      const exists = await this.diveSiteRepo.findOne({
        where: { id: dto.diveSiteId },
      });
      if (!exists) {
        throw new NotFoundException('Dive site not found');
      }
      this.assertCorrectionHasPayload(proposed, dto.message);
    } else {
      this.validateNewSiteProposal(proposed);
    }

    proposed = await this.privatizeProposedMediaUrls(proposed, userId);

    const row = this.contributionRepo.create({
      contribution_type:
        dto.type === CreateDiveSiteContributionTypeDto.correction
          ? 'correction'
          : 'new_site',
      dive_site_id:
        dto.type === CreateDiveSiteContributionTypeDto.correction
          ? dto.diveSiteId!
          : null,
      submitter_user_id: userId,
      proposed_data: proposed,
      message: dto.message?.trim() ?? null,
      status: 'pending',
    });
    const saved = await this.contributionRepo.save(row);
    let chatConversationId: string | null = null;
    let chatWarning: string | undefined;
    try {
      chatConversationId = await this.chatService.ensureContributionSupportThread(
        userId,
        saved.id,
      );
      if (!chatConversationId) {
        chatWarning =
          'Support chat could not be created yet; open Contributions to retry.';
      }
    } catch (err: unknown) {
      this.logger.warn(
        `ensureContributionSupportThread on create: ${err instanceof Error ? err.message : String(err)}`,
      );
      chatWarning =
        'Support chat could not be created yet; open Contributions to retry.';
    }
    return Object.assign(this.withSignedProposed(saved), {
      chatConversationId,
      ...(chatWarning ? { chatWarning } : {}),
    });
  }

  async listMine(
    userId: string,
    limit = 30,
  ): Promise<
    Array<DiveSiteContributionEntity & { chatConversationId: string | null }>
  > {
    const take = Math.min(Math.max(limit, 1), 100);
    const rows = await this.contributionRepo.find({
      where: { submitter_user_id: userId },
      order: { created_at: 'DESC' },
      take,
    });
    const siteNames = await this.lookupDiveSiteNames(
      rows.map((row) => row.dive_site_id),
    );
    return Promise.all(
      rows.map(async (row) => {
        const chatConversationId =
          await this.chatService.findContributionConversationId(row.id);
        return Object.assign(this.withSignedProposed(row), {
          chatConversationId,
          diveSiteName: this.contributionSiteName(row, siteNames),
        });
      }),
    );
  }

  async listAdmin(
    status?: string,
    limit = 50,
  ): Promise<
    Array<
      DiveSiteContributionEntity & { submitterEmail: string | null }
    >
  > {
    const take = Math.min(Math.max(limit, 1), 200);
    const rows =
      status && ['pending', 'approved', 'rejected'].includes(status)
        ? await this.contributionRepo.find({
            where: {
              status: status as DiveSiteContributionEntity['status'],
            },
            order: { created_at: 'DESC' },
            take,
          })
        : await this.contributionRepo.find({
            order: { created_at: 'DESC' },
            take,
          });
    const emails = await this.loadSubmitterEmails(
      rows.map((r) => r.submitter_user_id),
    );
    const siteNames = await this.lookupDiveSiteNames(
      rows.map((row) => row.dive_site_id),
    );
    return rows.map((c) =>
      Object.assign(this.withSignedProposed(c), {
        submitterEmail: emails.get(c.submitter_user_id) ?? null,
        diveSiteName: this.contributionSiteName(c, siteNames),
      }),
    );
  }

  private contributionSiteName(
    row: DiveSiteContributionEntity,
    known: Map<string, string>,
  ): string | null {
    const proposed = row.proposed_data?.name;
    if (typeof proposed === 'string' && proposed.trim()) return proposed.trim();
    const id = row.dive_site_id?.trim();
    if (!id) return null;
    return known.get(id) ?? null;
  }

  private async lookupDiveSiteNames(
    ids: Array<string | null>,
  ): Promise<Map<string, string>> {
    const uniq = [...new Set(ids.map((id) => id?.trim() ?? '').filter(Boolean))];
    const map = new Map<string, string>();
    if (!uniq.length) return map;
    const rows: { id: string; name: string }[] = await this.dataSource.query(
      `SELECT id::text AS id, name FROM dive_sites WHERE id = ANY($1::uuid[])`,
      [uniq],
    );
    for (const row of rows) {
      const name = String(row.name ?? '').trim();
      if (name) map.set(String(row.id), name);
    }
    return map;
  }

  private async loadSubmitterEmails(
    ids: string[],
  ): Promise<Map<string, string>> {
    const uniq = [...new Set(ids)].filter(Boolean);
    const map = new Map<string, string>();
    if (!uniq.length) return map;
    const rows: { id: string; email: string }[] = await this.dataSource.query(
      `SELECT id, email FROM users WHERE id = ANY($1::uuid[])`,
      [uniq],
    );
    for (const r of rows) {
      map.set(r.id, r.email);
    }
    return map;
  }

  async approve(id: string, adminId: string): Promise<{ success: boolean }> {
    await this.dataSource.transaction(async (manager) => {
      // Pessimistic lock: concurrent reject must not overwrite approved after
      // dive_sites was already mutated (lost-update on status).
      const c = await manager.findOne(DiveSiteContributionEntity, {
        where: { id },
        lock: { mode: 'pessimistic_write' },
      });
      if (!c) {
        throw new NotFoundException('Contribution not found');
      }
      if (c.status !== 'pending') {
        throw new BadRequestException('Contribution already processed');
      }

      const proposedForPublish = await this.publishProposedMediaUrls(
        (c.proposed_data ?? {}) as Record<string, unknown>,
      );

      if (c.contribution_type === 'correction') {
        if (!c.dive_site_id) {
          throw new BadRequestException('Missing dive site for correction');
        }
        await this.applyCorrection(
          manager,
          c.dive_site_id,
          proposedForPublish,
        );
      } else {
        await this.insertNewSite(manager, proposedForPublish);
      }

      c.status = 'approved';
      c.reviewed_by = adminId;
      c.reviewed_at = new Date();
      c.rejection_reason = null;
      await manager.save(c);
    });
    const updated = await this.contributionRepo.findOne({ where: { id } });
    if (updated) {
      await this.notifyReviewOutcome(updated, 'approved', adminId);
    }
    return { success: true };
  }

  async reject(
    id: string,
    adminId: string,
    reason?: string,
  ): Promise<{ success: boolean }> {
    // Same lock as approve — reject-after-approve must not flip status back
    // to rejected while the site row already exists / was patched.
    await this.dataSource.transaction(async (manager) => {
      const c = await manager.findOne(DiveSiteContributionEntity, {
        where: { id },
        lock: { mode: 'pessimistic_write' },
      });
      if (!c) {
        throw new NotFoundException('Contribution not found');
      }
      if (c.status !== 'pending') {
        throw new BadRequestException('Contribution already processed');
      }
      c.status = 'rejected';
      c.reviewed_by = adminId;
      c.reviewed_at = new Date();
      c.rejection_reason = reason?.trim() ?? null;
      await manager.save(c);
    });
    const updated = await this.contributionRepo.findOne({ where: { id } });
    if (updated) {
      await this.notifyReviewOutcome(updated, 'rejected', adminId);
    }
    return { success: true };
  }

  async getMineStats(userId: string): Promise<DiveSiteContributionMineStats> {
    const rows: DiveSiteContributionMineStats[] = await this.dataSource.query(
      `
      SELECT
        COUNT(*)::int AS total,
        COUNT(*) FILTER (WHERE status = 'pending')::int AS pending,
        COUNT(*) FILTER (WHERE status = 'approved')::int AS approved,
        COUNT(*) FILTER (WHERE status = 'rejected')::int AS rejected,
        COUNT(*) FILTER (WHERE contribution_type = 'new_site')::int AS "newSite",
        COUNT(*) FILTER (WHERE contribution_type = 'correction')::int AS correction
      FROM dive_site_contributions
      WHERE submitter_user_id = $1
      `,
      [userId],
    );
    const r = rows[0];
    return (
      r ?? {
        total: 0,
        pending: 0,
        approved: 0,
        rejected: 0,
        newSite: 0,
        correction: 0,
      }
    );
  }

  async listSubmitterLeaderboard(
    limit = 50,
  ): Promise<DiveSiteContributionSubmitterStatsRow[]> {
    const take = Math.min(Math.max(limit, 1), 200);
    return this.dataSource.query(
      `
      SELECT
        c.submitter_user_id AS "userId",
        MAX(u.email) AS email,
        COUNT(*)::int AS total,
        COUNT(*) FILTER (WHERE c.status = 'pending')::int AS pending,
        COUNT(*) FILTER (WHERE c.status = 'approved')::int AS approved,
        COUNT(*) FILTER (WHERE c.status = 'rejected')::int AS rejected,
        COUNT(*) FILTER (WHERE c.contribution_type = 'new_site')::int AS "newSite",
        COUNT(*) FILTER (WHERE c.contribution_type = 'correction')::int AS correction
      FROM dive_site_contributions c
      LEFT JOIN users u ON u.id = c.submitter_user_id
      GROUP BY c.submitter_user_id
      ORDER BY total DESC
      LIMIT $1
      `,
      [take],
    );
  }

  /**
   * Для админ-панели: создать тред поддержки (если ещё нет) и вернуть id беседы + deep link в приложение.
   */
  async getSupportChatForAdmin(
    contributionId: string,
    panelAdminUserId: string,
  ): Promise<{
    conversationId: string | null;
    deepLink: string | null;
    submitterEmail: string | null;
  }> {
    const c = await this.contributionRepo.findOne({
      where: { id: contributionId },
    });
    if (!c) {
      throw new NotFoundException('Contribution not found');
    }
    await this.chatService.ensureContributionSupportThread(
      c.submitter_user_id,
      c.id,
    );
    const convId = await this.chatService.findContributionConversationId(c.id);
    if (convId) {
      await this.chatService.ensureContributionSupportPanelAdmin(
        convId,
        panelAdminUserId,
      );
    }
    const emails = await this.loadSubmitterEmails([c.submitter_user_id]);
    return {
      conversationId: convId,
      deepLink: convId ? `divehub://chat?conversationId=${convId}` : null,
      submitterEmail: emails.get(c.submitter_user_id) ?? null,
    };
  }

  private async notifyReviewOutcome(
    c: DiveSiteContributionEntity,
    outcome: 'approved' | 'rejected',
    reviewerId: string,
  ): Promise<void> {
    try {
      await this.chatService.ensureContributionSupportThread(
        c.submitter_user_id,
        c.id,
      );
      const posted = await this.chatService.postContributionReviewMessage(
        c.id,
        reviewerId,
        outcome,
        c.rejection_reason,
      );
      if (posted) {
        return;
      }
    } catch (err) {
      this.logger.warn(
        `notifyReviewOutcome chat: ${err instanceof Error ? err.message : String(err)}`,
      );
    }
    const convId = await this.chatService.findContributionConversationId(c.id);
    const title =
      outcome === 'approved' ? 'Заявка по дайв-сайту принята' : 'Заявка отклонена';
    const body =
      outcome === 'approved'
        ? 'Ваше предложение одобрено.'
        : c.rejection_reason
          ? `Отклонено: ${c.rejection_reason}`
          : 'Ваша заявка отклонена.';
    try {
      await this.notificationsService.createForUser(c.submitter_user_id, {
        type: convId ? 'message' : 'system',
        title,
        message: body.slice(0, 8000),
        icon: 'bell',
        actionUrl: convId
          ? `divehub://chat?conversationId=${convId}`
          : null,
      });
    } catch (e) {
      this.logger.warn(
        `notifyReviewOutcome inbox: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
    try {
      // Match inbox type so PushService applies newMessages (message) vs master-only (system).
      const pushType = convId ? 'message' : 'system';
      await this.pushService.notifyUsers([c.submitter_user_id], title, body, {
        type: pushType,
        ...(convId
          ? {
              conversationId: convId,
              actionUrl: `divehub://chat?conversationId=${convId}`,
            }
          : {}),
      });
    } catch (e) {
      this.logger.warn(
        `notifyReviewOutcome push: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
  }

  private assertCorrectionHasPayload(
    proposed: Record<string, unknown>,
    message?: string,
  ): void {
    const hasPatch = [...PATCH_KEYS, 'latitude', 'longitude', 'lat', 'lng', 'lon'].some(
      (k) =>
        Object.prototype.hasOwnProperty.call(proposed, k) &&
        proposed[k] !== undefined &&
        proposed[k] !== null,
    );
    const msg = message?.trim();
    if (!hasPatch && !msg) {
      throw new BadRequestException(
        'Describe the inaccuracy or provide corrected fields in proposedData',
      );
    }
  }

  private validateNewSiteProposal(p: Record<string, unknown>): void {
    const name = p.name;
    const lat = p.latitude ?? p.lat;
    const lng = p.longitude ?? p.lng ?? p.lon;
    if (typeof name !== 'string' || !name.trim()) {
      throw new BadRequestException('New site: name is required in proposedData');
    }
    const latN = Number(lat);
    const lngN = Number(lng);
    if (!Number.isFinite(latN) || !Number.isFinite(lngN)) {
      throw new BadRequestException(
        'New site: valid latitude and longitude are required in proposedData',
      );
    }
    if (latN < -90 || latN > 90 || lngN < -180 || lngN > 180) {
      throw new BadRequestException('Invalid coordinates');
    }
    this.clampProposedNumericFields(p);
  }

  /** Clamp depth/difficulty (and reject out-of-range coords) before approve writes. */
  private clampProposedNumericFields(p: Record<string, unknown>): void {
    const latRaw = p.latitude ?? p.lat;
    const lngRaw = p.longitude ?? p.lng ?? p.lon;
    if (latRaw !== undefined && latRaw !== null) {
      const latN = Number(latRaw);
      if (!Number.isFinite(latN) || latN < -90 || latN > 90) {
        throw new BadRequestException('Invalid latitude in proposedData');
      }
    }
    if (lngRaw !== undefined && lngRaw !== null) {
      const lngN = Number(lngRaw);
      if (!Number.isFinite(lngN) || lngN < -180 || lngN > 180) {
        throw new BadRequestException('Invalid longitude in proposedData');
      }
    }
    if (
      Object.prototype.hasOwnProperty.call(p, 'difficulty_level') &&
      p.difficulty_level !== undefined &&
      p.difficulty_level !== null
    ) {
      const d = Number(p.difficulty_level);
      if (!Number.isFinite(d)) {
        throw new BadRequestException('Invalid difficulty_level');
      }
      p.difficulty_level = Math.min(5, Math.max(1, Math.round(d)));
    }
    for (const key of ['depth_min', 'depth_max'] as const) {
      if (
        !Object.prototype.hasOwnProperty.call(p, key) ||
        p[key] === undefined ||
        p[key] === null
      ) {
        continue;
      }
      const n = Number(p[key]);
      if (!Number.isFinite(n)) {
        throw new BadRequestException(`Invalid ${key}`);
      }
      p[key] = Math.min(200, Math.max(0, n));
    }
    if (
      typeof p.depth_min === 'number' &&
      typeof p.depth_max === 'number' &&
      p.depth_min > p.depth_max
    ) {
      const tmp = p.depth_min;
      p.depth_min = p.depth_max;
      p.depth_max = tmp;
    }
  }

  private async applyCorrection(
    manager: EntityManager,
    siteId: string,
    proposed: Record<string, unknown>,
  ): Promise<void> {
    // Lock the site row so concurrent approved corrections cannot interleave
    // location UPDATE + field PATCH (lost updates across two admins).
    const site = await manager.findOne(DiveSiteEntity, {
      where: { id: siteId },
      lock: { mode: 'pessimistic_write' },
    });
    if (!site) {
      throw new NotFoundException('Dive site not found');
    }

    const latRaw = proposed.latitude ?? proposed.lat;
    const lngRaw = proposed.longitude ?? proposed.lng ?? proposed.lon;
    let latN: number | undefined;
    let lngN: number | undefined;
    if (latRaw !== undefined && latRaw !== null) {
      latN = Number(latRaw);
    }
    if (lngRaw !== undefined && lngRaw !== null) {
      lngN = Number(lngRaw);
    }
    if (
      (latN !== undefined && !Number.isFinite(latN)) ||
      (lngN !== undefined && !Number.isFinite(lngN))
    ) {
      throw new BadRequestException('Invalid coordinates in proposedData');
    }
    this.clampProposedNumericFields(proposed);
    if (latN !== undefined) {
      latN = Number(proposed.latitude ?? proposed.lat ?? latN);
    }
    if (lngN !== undefined) {
      lngN = Number(proposed.longitude ?? proposed.lng ?? proposed.lon ?? lngN);
    }
    if (latN !== undefined && lngN !== undefined) {
      await manager.query(
        `UPDATE dive_sites SET location = ST_SetSRID(ST_MakePoint($1, $2), 4326)::geography WHERE id = $3`,
        [lngN, latN, siteId],
      );
    }

    const mutable = site as unknown as Record<string, unknown>;
    for (const key of PATCH_KEYS) {
      if (
        !Object.prototype.hasOwnProperty.call(proposed, key) ||
        proposed[key] === undefined
      ) {
        continue;
      }
      mutable[key] = proposed[key];
    }
    await manager.save(site);
  }

  private async insertNewSite(
    manager: EntityManager,
    proposed: Record<string, unknown>,
  ): Promise<void> {
    const name = String(proposed.name).trim();
    const lat = Number(proposed.latitude ?? proposed.lat);
    const lng = Number(proposed.longitude ?? proposed.lng ?? proposed.lon);
    const description =
      typeof proposed.description === 'string' ? proposed.description : null;
    const country =
      typeof proposed.country === 'string' ? proposed.country : null;
    const region =
      typeof proposed.region === 'string' ? proposed.region : null;
    const address =
      typeof proposed.address === 'string' ? proposed.address : null;
    const siteTypes = Array.isArray(proposed.site_types)
      ? (proposed.site_types as unknown[]).map(String)
      : ['reef'];
    this.clampProposedNumericFields(proposed);
    const difficulty =
      typeof proposed.difficulty_level === 'number'
        ? proposed.difficulty_level
        : Number(proposed.difficulty_level) || 2;
    const depthMin =
      proposed.depth_min !== undefined && proposed.depth_min !== null
        ? Number(proposed.depth_min)
        : 5;
    const depthMax =
      proposed.depth_max !== undefined && proposed.depth_max !== null
        ? Number(proposed.depth_max)
        : 30;
    const waterTempMin =
      proposed.water_temp_min !== undefined && proposed.water_temp_min !== null
        ? Number(proposed.water_temp_min)
        : null;
    const waterTempMax =
      proposed.water_temp_max !== undefined && proposed.water_temp_max !== null
        ? Number(proposed.water_temp_max)
        : null;
    const seasonality =
      proposed.seasonality && typeof proposed.seasonality === 'object'
        ? proposed.seasonality
        : null;
    const accessType = Array.isArray(proposed.access_type)
      ? (proposed.access_type as unknown[]).map(String)
      : ['boat'];
    const priceFrom =
      proposed.price_from !== undefined && proposed.price_from !== null
        ? Number(proposed.price_from)
        : null;
    const marineLife = Array.isArray(proposed.marine_life)
      ? (proposed.marine_life as unknown[]).map(String)
      : [];
    const photoUrls = Array.isArray(proposed.photo_urls)
      ? (proposed.photo_urls as unknown[]).map(String)
      : [];
    const videoUrls = Array.isArray(proposed.video_urls)
      ? (proposed.video_urls as unknown[]).map(String)
      : [];
    const aiSummary =
      typeof proposed.ai_summary === 'string' ? proposed.ai_summary : null;

    await manager.query(
      `
      INSERT INTO dive_sites (
        name, description, location, country, region, address,
        site_types, difficulty_level, depth_min, depth_max,
        water_temp_min, water_temp_max, seasonality, access_type, price_from,
        average_rating, review_count, photo_urls, video_urls, marine_life,
        is_active, status, ai_summary, affiliated_centers
      ) VALUES (
        $1, $2, ST_SetSRID(ST_MakePoint($3, $4), 4326)::geography, $5, $6, $7,
        $8::text[], $9, $10, $11, $12, $13, $14::jsonb, $15::text[], $16,
        0, 0, $17::text[], $18::text[], $19::text[],
        true, $20, $21, '{}'::uuid[]
      )
    `,
      [
        name,
        description,
        lng,
        lat,
        country,
        region,
        address,
        siteTypes,
        difficulty,
        depthMin,
        depthMax,
        waterTempMin,
        waterTempMax,
        seasonality,
        accessType,
        priceFrom,
        photoUrls,
        videoUrls,
        marineLife,
        DiveSiteStatus.PUBLISHED,
        aiSummary,
      ],
    );
  }
}
