import {
  ForbiddenException,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { In, IsNull, Repository } from 'typeorm';
import { DiveLogEntity } from './entities/dive-log.entity';
import { DiveSiteEntity } from '../dive-sites/entities/dive-site.entity';
import { FeedPost } from '../feed/entities/feed-post.entity';
import { MediaService } from '../media/media.service';
import { extractPublicMediaName } from '../media/media-signed-url.util';
import { filterPublicMediaUrls } from '../common/media-url.util';
import { DiveLogModerationStatus } from '../common/statuses';
import { CreateDiveLogDto } from './dto/create-dive-log.dto';

/** Public-by-site listing: no notes / buddy / exact GPS (opt-in share ≠ full dump). */
function toPublicDiveLogCard(log: DiveLogEntity): Record<string, unknown> {
  return {
    id: log.id,
    userId: log.userId,
    diveSiteId: log.diveSiteId,
    diveCenterId: log.diveCenterId,
    country: log.country,
    title: log.title,
    locationName: log.locationName,
    date: log.date,
    duration: log.duration,
    maxDepth: log.maxDepth,
    averageDepth: log.averageDepth,
    waterTemperature: log.waterTemperature,
    visibility: log.visibility,
    current: log.current,
    diveType: log.diveType,
    photoUrls: Array.isArray(log.photoUrls) ? log.photoUrls : [],
    videoUrls: Array.isArray(log.videoUrls) ? log.videoUrls : [],
    fishSpecies: Array.isArray(log.fishSpecies) ? log.fishSpecies : [],
    isPublished: log.isPublished,
    createdAt: log.createdAt,
    updatedAt: log.updatedAt,
  };
}

@Injectable()
export class DiveLogsService {
  private readonly logger = new Logger(DiveLogsService.name);

  constructor(
    @InjectRepository(DiveLogEntity)
    private readonly diveLogRepository: Repository<DiveLogEntity>,
    @InjectRepository(DiveSiteEntity)
    private readonly diveSitesRepository: Repository<DiveSiteEntity>,
    @InjectRepository(FeedPost)
    private readonly feedPostRepository: Repository<FeedPost>,
    private readonly mediaService: MediaService,
  ) {}

  async create(userId: string, dto: CreateDiveLogDto): Promise<DiveLogEntity> {
    const clientRequestId = dto.clientRequestId?.trim() || null;
    if (clientRequestId) {
      const existing = await this.diveLogRepository.findOne({
        where: { userId, clientRequestId, deletedAt: IsNull() },
      });
      if (existing) {
        const [enriched] = await this.enrichCountries([existing]);
        return enriched;
      }
    }

    let country = dto.country?.trim() || null;
    if (!country && dto.diveSiteId) {
      const site = await this.diveSitesRepository.findOne({
        where: { id: dto.diveSiteId },
        select: ['id', 'country'],
      });
      country = site?.country?.trim() || null;
    }

    const row = this.diveLogRepository.create({
      userId,
      diveSiteId: dto.diveSiteId ?? null,
      diveCenterId: dto.diveCenterId ?? null,
      buddy: dto.buddy?.trim() ? dto.buddy.trim() : null,
      country,
      title: dto.title?.trim() ? dto.title.trim() : null,
      locationName: dto.locationName?.trim() ? dto.locationName.trim() : null,
      latitude:
        dto.latitude != null && Number.isFinite(dto.latitude)
          ? dto.latitude
          : null,
      longitude:
        dto.longitude != null && Number.isFinite(dto.longitude)
          ? dto.longitude
          : null,
      date: dto.date,
      startTime: dto.startTime ? new Date(dto.startTime) : null,
      endTime: dto.endTime ? new Date(dto.endTime) : null,
      duration: dto.duration,
      maxDepth: dto.maxDepth,
      averageDepth: dto.averageDepth ?? null,
      waterTemperature: dto.waterTemperature ?? null,
      visibility: dto.visibility ?? null,
      current: dto.current ?? null,
      diveType: dto.diveType ?? null,
      notes: dto.notes ?? null,
      // Public media only — blocks private URL plant → soft-delete erase / resign leak.
      photoUrls: filterPublicMediaUrls(dto.photoUrls),
      videoUrls: filterPublicMediaUrls(dto.videoUrls),
      fishSpecies: dto.fishSpecies ?? [],
      isPublished: dto.isPublished ?? null,
      clientRequestId,
    });
    try {
      const saved = await this.diveLogRepository.save(row);
      await this.applyUserDiveStatsDelta(userId, {
        divesDelta: 1,
        timeDelta: Number(saved.duration) || 0,
        candidateMaxDepth: saved.maxDepth,
      });
      return saved;
    } catch (err) {
      // Race: concurrent retry with same clientRequestId — return the winner.
      if (clientRequestId && this.isUniqueViolation(err)) {
        const existing = await this.diveLogRepository.findOne({
          where: { userId, clientRequestId, deletedAt: IsNull() },
        });
        if (existing) {
          const [enriched] = await this.enrichCountries([existing]);
          return enriched;
        }
      }
      throw err;
    }
  }

  /**
   * Keep users.totalDives / totalDiveTime / maxDepth in sync with live logs so
   * showNumberOfDives (friends/feed/summary) is not permanently stuck at 0.
   */
  private async applyUserDiveStatsDelta(
    userId: string,
    opts: {
      divesDelta: number;
      timeDelta: number;
      candidateMaxDepth?: number | null;
      recomputeMaxDepth?: boolean;
    },
  ): Promise<void> {
    const divesDelta = opts.divesDelta;
    const timeDelta = opts.timeDelta;
    if (divesDelta === 0 && timeDelta === 0 && !opts.recomputeMaxDepth) {
      if (
        opts.candidateMaxDepth == null ||
        !Number.isFinite(opts.candidateMaxDepth)
      ) {
        return;
      }
    }
    try {
      if (opts.recomputeMaxDepth) {
        await this.diveLogRepository.manager.query(
          `
          UPDATE users u SET
            "totalDives" = GREATEST(0, COALESCE(u."totalDives", 0) + $2),
            "totalDiveTime" = GREATEST(0, COALESCE(u."totalDiveTime", 0) + $3),
            "maxDepth" = (
              SELECT MAX(dl."maxDepth") FROM dive_logs dl
              WHERE dl."userId" = u.id AND dl."deletedAt" IS NULL
            ),
            "updatedAt" = NOW()
          WHERE u.id = $1::uuid
          `,
          [userId, divesDelta, timeDelta],
        );
        return;
      }
      const depth =
        opts.candidateMaxDepth != null && Number.isFinite(opts.candidateMaxDepth)
          ? opts.candidateMaxDepth
          : null;
      await this.diveLogRepository.manager.query(
        `
        UPDATE users SET
          "totalDives" = GREATEST(0, COALESCE("totalDives", 0) + $2),
          "totalDiveTime" = GREATEST(0, COALESCE("totalDiveTime", 0) + $3),
          "maxDepth" = CASE
            WHEN $4::float8 IS NULL THEN "maxDepth"
            WHEN "maxDepth" IS NULL THEN $4::float8
            ELSE GREATEST("maxDepth", $4::float8)
          END,
          "updatedAt" = NOW()
        WHERE id = $1::uuid
        `,
        [userId, divesDelta, timeDelta, depth],
      );
    } catch (e) {
      this.logger.warn(
        `applyUserDiveStatsDelta failed for ${userId}: ${
          e instanceof Error ? e.message : String(e)
        }`,
      );
    }
  }

  private isUniqueViolation(err: unknown): boolean {
    const code =
      err && typeof err === 'object' && 'code' in err
        ? String((err as { code?: unknown }).code)
        : '';
    // Postgres unique_violation
    return code === '23505';
  }

  async listForUser(requesterId: string, requestedUserId?: string) {
    const userId = requestedUserId || requesterId;
    if (userId !== requesterId) {
      throw new ForbiddenException('Not allowed to view other user dive logs');
    }
    const rows = await this.diveLogRepository.find({
      where: { userId, deletedAt: IsNull() },
      order: { date: 'DESC', createdAt: 'DESC' },
    });
    return this.enrichCountries(rows);
  }

  async listPublicByDiveSite(diveSiteId?: string, limit = 20) {
    if (!diveSiteId) {
      return [];
    }
    const lim = Math.min(Math.max(limit, 1), 100);
    // Only logs the owner published AND opted into shareLogbook (iOS contract).
    // Admin-hidden / removed logs must not reappear here.
    const rows = await this.diveLogRepository
      .createQueryBuilder('log')
      .innerJoin(
        'users',
        'u',
        'u.id = log.userId AND u."shareLogbook" = true',
      )
      .where('log.diveSiteId = :diveSiteId', { diveSiteId })
      .andWhere('log.deletedAt IS NULL')
      .andWhere('log.isPublished = true')
      .andWhere('LOWER(COALESCE(log.moderationStatus, :pub)) IN (:...ok)', {
        pub: DiveLogModerationStatus.PUBLISHED,
        ok: [
          DiveLogModerationStatus.PUBLISHED,
          DiveLogModerationStatus.RESTORED,
        ],
      })
      .orderBy('log.date', 'DESC')
      .addOrderBy('log.createdAt', 'DESC')
      .take(lim)
      .getMany();
    const enriched = await this.enrichCountries(rows);
    return enriched.map(toPublicDiveLogCard);
  }

  /**
   * Soft-delete a dive log owned by the requester.
   * Clears media URL arrays + unlinks unreferenced public UUID files only
   * (never private user-media — planting foreign private URLs must not erase them).
   */
  async softDeleteOwn(userId: string, logId: string): Promise<void> {
    const log = await this.diveLogRepository.findOne({ where: { id: logId } });
    if (!log || log.deletedAt) {
      throw new NotFoundException('Dive log not found');
    }
    if (log.userId !== userId) {
      throw new ForbiddenException('Not allowed to delete this dive log');
    }

    const linkedPosts = await this.feedPostRepository.find({
      where: { diveLogId: logId, userId },
      select: ['id', 'photos', 'videos'],
    });
    const mediaUrls: Array<string | null | undefined> = [
      ...(log.photoUrls ?? []),
      ...(log.videoUrls ?? []),
    ];
    for (const p of linkedPosts) {
      mediaUrls.push(...(p.photos ?? []), ...(p.videos ?? []));
    }

    const deletedAt = new Date();
    log.deletedAt = deletedAt;
    log.photoUrls = [];
    log.videoUrls = [];
    log.notes = null;
    await this.diveLogRepository.save(log);
    await this.applyUserDiveStatsDelta(userId, {
      divesDelta: -1,
      timeDelta: -(Number(log.duration) || 0),
      recomputeMaxDepth: true,
    });

    // Cascade: clear feed media too — soft-deleted posts must not keep public URLs.
    await this.feedPostRepository
      .createQueryBuilder()
      .update(FeedPost)
      .set({
        deletedAt,
        photos: [],
        videos: [],
        content: null,
      })
      .where('"diveLogId" = :logId', { logId })
      .andWhere('"userId" = :userId', { userId })
      .execute();

    try {
      const safe = await this.collectUnreferencedPublicMedia(mediaUrls);
      await this.mediaService.bestEffortUnlinkPublicUrls(safe);
    } catch (e) {
      this.logger.warn(`softDeleteOwn media unlink failed for ${logId}: ${e}`);
    }
  }

  /** Public filenames not still referenced by other live dive logs / feed posts. */
  private async collectUnreferencedPublicMedia(
    urls: Array<string | null | undefined>,
  ): Promise<string[]> {
    const names = new Set<string>();
    for (const raw of urls) {
      const name = extractPublicMediaName(raw || '');
      if (name) names.add(name);
    }
    const safe: string[] = [];
    for (const name of names) {
      const pattern = `%${name}%`;
      const logCount = await this.diveLogRepository
        .createQueryBuilder('l')
        .where('l.deletedAt IS NULL')
        .andWhere(
          '(CAST(l.photoUrls AS text) LIKE :p OR CAST(l.videoUrls AS text) LIKE :p)',
          { p: pattern },
        )
        .getCount();
      if (logCount > 0) continue;
      const postCount = await this.feedPostRepository
        .createQueryBuilder('p')
        .where('p.deletedAt IS NULL')
        .andWhere(
          '(CAST(p.photos AS text) LIKE :p OR CAST(p.videos AS text) LIKE :p)',
          { p: pattern },
        )
        .getCount();
      if (postCount > 0) continue;
      safe.push(`/api/media/files/${name}`);
    }
    return safe;
  }

  /** Fill missing country from linked dive sites (for achievements / UI). */
  private async enrichCountries(
    rows: DiveLogEntity[],
  ): Promise<DiveLogEntity[]> {
    const missingIds = [
      ...new Set(
        rows
          .filter((r) => !r.country?.trim() && r.diveSiteId)
          .map((r) => r.diveSiteId as string),
      ),
    ];
    if (missingIds.length === 0) return rows;

    const sites = await this.diveSitesRepository.find({
      where: { id: In(missingIds) },
      select: ['id', 'country'],
    });
    const byId = new Map(
      sites.map((s) => [s.id, s.country?.trim() || null] as const),
    );
    for (const row of rows) {
      if (!row.country?.trim() && row.diveSiteId) {
        const c = byId.get(row.diveSiteId);
        if (c) row.country = c;
      }
    }
    return rows;
  }
}
