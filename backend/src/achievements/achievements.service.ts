import { BadRequestException, Injectable } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { UserAchievementEntity } from './entities/user-achievement.entity';
import { SyncAchievementsDto } from './dto/sync-achievements.dto';
import { isAllowedAchievementId } from './achievement-catalog';

@Injectable()
export class AchievementsService {
  constructor(
    @InjectRepository(UserAchievementEntity)
    private readonly repo: Repository<UserAchievementEntity>,
  ) {}

  async listForUser(userId: string) {
    const rows = await this.repo.find({
      where: { userId },
      order: { unlockedAt: 'ASC' },
    });
    return {
      items: rows.map((r) => ({
        id: r.achievementId,
        unlockedAt: r.unlockedAt.toISOString(),
      })),
    };
  }

  /**
   * Upsert unlocks from client. Keep the earliest unlockedAt on conflict.
   * Unknown achievement IDs are rejected (catalog allowlist).
   */
  async syncForUser(userId: string, dto: SyncAchievementsDto) {
    const incoming = (dto.items ?? []).filter(
      (i) => i?.id?.trim() && i.unlockedAt,
    );
    if (incoming.length === 0) {
      return this.listForUser(userId);
    }

    const unknown = [
      ...new Set(
        incoming
          .map((i) => i.id.trim())
          .filter((id) => !isAllowedAchievementId(id)),
      ),
    ];
    if (unknown.length) {
      throw new BadRequestException(
        `Unknown achievement id(s): ${unknown.slice(0, 5).join(', ')}`,
      );
    }

    const existing = await this.repo.find({ where: { userId } });
    const byId = new Map(existing.map((e) => [e.achievementId, e]));

    for (const item of incoming) {
      const id = item.id.trim();
      const at = new Date(item.unlockedAt);
      if (Number.isNaN(at.getTime())) continue;

      const prev = byId.get(id);
      if (!prev) {
        const row = this.repo.create({
          userId,
          achievementId: id,
          unlockedAt: at,
        });
        byId.set(id, await this.repo.save(row));
        continue;
      }
      if (at.getTime() < prev.unlockedAt.getTime()) {
        prev.unlockedAt = at;
        byId.set(id, await this.repo.save(prev));
      }
    }

    return this.listForUser(userId);
  }
}
