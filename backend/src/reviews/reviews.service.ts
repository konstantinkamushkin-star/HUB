import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectDataSource, InjectRepository } from '@nestjs/typeorm';
import { DataSource, In, Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { DiveSiteEntity } from '../dive-sites/entities/dive-site.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { CreateReviewDto } from './dto/create-review.dto';
import { UpdateReviewDto } from './dto/update-review.dto';
import { ReviewableType } from './types/reviewable-type.enum';
import { ReviewEntity } from './entities/review.entity';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { withFreshPrivateMediaSignature } from '../media/media-signed-url.util';
import { MediaService } from '../media/media.service';
import { RuAccountService } from '../ru-accounts/ru-account.service';
import { UserAccountStatus } from '../common/statuses';

@Injectable()
export class ReviewsService {
  constructor(
    @InjectRepository(ReviewEntity)
    private readonly reviewRepository: Repository<ReviewEntity>,
    @InjectRepository(User)
    private readonly userRepository: Repository<User>,
    @InjectRepository(DiveCenterEntity)
    private readonly diveCenterRepository: Repository<DiveCenterEntity>,
    @InjectRepository(DiveSiteEntity)
    private readonly diveSiteRepository: Repository<DiveSiteEntity>,
    @InjectRepository(ShopEntity)
    private readonly shopRepository: Repository<ShopEntity>,
    @InjectDataSource()
    private readonly dataSource: DataSource,
    private readonly configService: ConfigService,
    private readonly mediaService: MediaService,
    private readonly ruAccounts: RuAccountService,
  ) {}

  private signAvatar(url: string | null | undefined): string | null {
    return withFreshPrivateMediaSignature(
      url,
      resolveJwtSecret(this.configService),
      { ownerUserId: null },
    );
  }

  /** On-read: move legacy public avatar files into private user-media. */
  private async migrateAvatarIfNeeded(user: User): Promise<User> {
    const raw = user.avatarUrl?.trim();
    if (!raw || raw.startsWith('preset:')) return user;
    const next = await this.mediaService.ensurePrivateUserMediaUrl(raw);
    if (!next || next === raw) return user;
    user.avatarUrl = next;
    await this.ruAccounts.patchAvatar(user.id, next);
    await this.userRepository.update(user.id, {
      avatarUrl: this.ruAccounts.nlAvatarColumnValue(user, next),
    });
    return user;
  }

  async createReview(userId: string, dto: CreateReviewDto) {
    await this.assertReviewableExists(dto.reviewableType, dto.reviewableId);
    await this.assertReviewEligibility(userId, dto.reviewableType, dto.reviewableId);

    const existing = await this.reviewRepository.findOne({
      where: {
        userId,
        reviewableType: dto.reviewableType,
        reviewableId: dto.reviewableId,
      },
    });
    if (existing) {
      throw new ConflictException(
        'You already reviewed this place. Edit or delete your existing review.',
      );
    }

    const language = dto.language?.trim() ? dto.language.trim() : 'en';
    try {
      const saved = await this.reviewRepository.save(
        this.reviewRepository.create({
          userId,
          reviewableType: dto.reviewableType,
          reviewableId: dto.reviewableId,
          rating: dto.rating,
          text: dto.text.trim(),
          language,
          categories: null,
        }),
      );

      await this.recalculateAggregates(dto.reviewableType, dto.reviewableId);
      return this.toResponse(saved);
    } catch (err: unknown) {
      // Concurrent create race against idx_reviews_user_reviewable_unique.
      if (this.isUniqueViolation(err)) {
        throw new ConflictException(
          'You already reviewed this place. Edit or delete your existing review.',
        );
      }
      throw err;
    }
  }

  private isUniqueViolation(err: unknown): boolean {
    const code =
      err &&
      typeof err === 'object' &&
      'driverError' in err &&
      err.driverError &&
      typeof err.driverError === 'object' &&
      'code' in err.driverError
        ? String((err.driverError as { code?: string }).code ?? '')
        : err && typeof err === 'object' && 'code' in err
          ? String((err as { code?: string }).code ?? '')
          : '';
    return code === '23505';
  }

  async updateReview(userId: string, reviewId: string, dto: UpdateReviewDto) {
    const review = await this.reviewRepository.findOne({ where: { id: reviewId } });
    if (!review) {
      throw new NotFoundException('Review not found');
    }
    if (review.userId !== userId) {
      throw new ForbiddenException('You can only edit your own review');
    }
    if (dto.rating == null && dto.text == null && dto.language == null) {
      throw new BadRequestException('Nothing to update');
    }
    if (dto.rating != null) {
      review.rating = dto.rating;
    }
    if (dto.text != null) {
      review.text = dto.text.trim();
    }
    if (dto.language?.trim()) {
      review.language = dto.language.trim();
    }
    const saved = await this.reviewRepository.save(review);
    await this.recalculateAggregates(saved.reviewableType, saved.reviewableId);
    return this.toResponse(saved);
  }

  async deleteReview(userId: string, reviewId: string) {
    const review = await this.reviewRepository.findOne({ where: { id: reviewId } });
    if (!review) {
      throw new NotFoundException('Review not found');
    }
    if (review.userId !== userId) {
      throw new ForbiddenException('You can only delete your own review');
    }
    const { reviewableType, reviewableId } = review;
    await this.reviewRepository.delete({ id: reviewId });
    await this.recalculateAggregates(reviewableType, reviewableId);
    return { success: true };
  }

  async listReviews(reviewableType: string, reviewableId: string) {
    const type = Object.values(ReviewableType).includes(reviewableType as ReviewableType)
      ? (reviewableType as ReviewableType)
      : null;
    if (!type) {
      throw new BadRequestException('Invalid reviewable type');
    }

    const rows = await this.reviewRepository.find({
      where: { reviewableType: type, reviewableId },
      order: { createdAt: 'DESC', updatedAt: 'DESC' },
    });

    // Read-only: aggregates update on create/update/delete only.
    // Never write-on-read — public GET must not amplify DB writes (DoS).

    if (rows.length === 0) {
      return [];
    }

    const visible = rows.filter((r) => r.text !== '[redacted-gdpr]');
    if (visible.length === 0) {
      return [];
    }

    const userIds = Array.from(new Set(visible.map((r) => r.userId)));
    const users = await this.userRepository.find({
      where: { id: In(userIds) },
    });
    const migrated = await Promise.all(
      users.map((u) => this.migrateAvatarIfNeeded(u)),
    );
    const userMap = new Map(migrated.map((u) => [u.id, u]));

    return visible
      .filter((r) => {
        const u = userMap.get(r.userId);
        if (!u || u.deletedAt) return false;
        return u.accountStatus === UserAccountStatus.ACTIVE;
      })
      .map((r) => this.mapRow(r, userMap.get(r.userId)));
  }

  /**
   * Stop drive-by rating manipulation:
   * - dive_center / instructor → confirmed/completed booking with that party
   * - dive_site → booking for that site / affiliated center, or published log visit
   * - shop → booking at a dive center owned by the same shop owner (purchase proxy)
   */
  private async assertReviewEligibility(
    userId: string,
    reviewableType: ReviewableType,
    reviewableId: string,
  ): Promise<void> {
    if (reviewableType === ReviewableType.dive_center) {
      await this.assertBookingWithParty(userId, 'dive_center_id', reviewableId, {
        missing:
          'Complete a booking at this dive center before reviewing',
      });
      return;
    }
    if (reviewableType === ReviewableType.instructor) {
      await this.assertBookingWithParty(userId, 'instructor_id', reviewableId, {
        missing: 'Complete a booking with this instructor before reviewing',
      });
      return;
    }
    if (reviewableType === ReviewableType.dive_site) {
      await this.assertDiveSiteVisitProof(userId, reviewableId);
      return;
    }
    if (reviewableType === ReviewableType.shop) {
      await this.assertShopPurchaseProof(userId, reviewableId);
      return;
    }
  }

  /**
   * `completed` always counts. `confirmed` only after the booking window ended
   * (prevents early confirm → unlock reviews before the dive).
   */
  private static readonly bookingEligibleSql = `
    (
      LOWER(TRIM(status::text)) = 'completed'
      OR (
        LOWER(TRIM(status::text)) = 'confirmed'
        AND COALESCE(date_end, date) < NOW()
      )
    )
  `;

  private static readonly bookingEligibleSqlAliased = `
    (
      LOWER(TRIM(b.status::text)) = 'completed'
      OR (
        LOWER(TRIM(b.status::text)) = 'confirmed'
        AND COALESCE(b.date_end, b.date) < NOW()
      )
    )
  `;

  private async assertBookingWithParty(
    userId: string,
    column: 'dive_center_id' | 'instructor_id',
    partyId: string,
    messages: { missing: string },
  ): Promise<void> {
    const rows = await this.dataSource.query(
      `
      SELECT 1
      FROM bookings
      WHERE user_id = $1::uuid
        AND ${column} = $2::uuid
        AND ${ReviewsService.bookingEligibleSql}
      LIMIT 1
      `,
      [userId, partyId],
    );
    if (!rows.length) {
      throw new ForbiddenException(messages.missing);
    }
  }

  private async assertDiveSiteVisitProof(
    userId: string,
    diveSiteId: string,
  ): Promise<void> {
    const direct = await this.dataSource.query(
      `
      SELECT 1
      FROM bookings
      WHERE user_id = $1::uuid
        AND dive_site_id = $2::uuid
        AND ${ReviewsService.bookingEligibleSql}
      LIMIT 1
      `,
      [userId, diveSiteId],
    );
    if (direct.length) return;

    const affiliated = await this.dataSource.query(
      `
      SELECT 1
      FROM bookings b
      INNER JOIN dive_centers c ON c.id = b.dive_center_id AND c.deleted_at IS NULL
      WHERE b.user_id = $1::uuid
        AND ${ReviewsService.bookingEligibleSqlAliased}
        AND $2::uuid = ANY(c.affiliated_sites)
      LIMIT 1
      `,
      [userId, diveSiteId],
    );
    if (affiliated.length) return;

    // Published visit log as fallback when bookings omit dive_site_id.
    const logs = await this.dataSource.query(
      `
      SELECT 1
      FROM dive_logs
      WHERE "userId" = $1::uuid
        AND "diveSiteId" = $2::uuid
        AND "deletedAt" IS NULL
        AND COALESCE("isPublished", true) = true
        AND LOWER(TRIM(COALESCE("moderationStatus", 'published'))) IN
          ('published', 'restored')
      LIMIT 1
      `,
      [userId, diveSiteId],
    );
    if (logs.length) return;

    throw new ForbiddenException(
      'Complete a booking or publish a dive log at this site before reviewing',
    );
  }

  private async assertShopPurchaseProof(
    userId: string,
    shopId: string,
  ): Promise<void> {
    const shops = await this.dataSource.query(
      `
      SELECT owner_id
      FROM shops
      WHERE id = $1::uuid
      LIMIT 1
      `,
      [shopId],
    );
    if (!shops.length) {
      throw new NotFoundException('Review target not found');
    }
    const ownerId = shops[0]?.owner_id
      ? String(shops[0].owner_id)
      : '';
    if (ownerId && ownerId === userId) {
      throw new ForbiddenException('Shop owners cannot review their own shop');
    }
    if (!ownerId) {
      throw new ForbiddenException(
        "Complete a booking with this shop's dive center before reviewing",
      );
    }
    // shop_orders have no customer user_id yet — treat a confirmed/completed
    // booking at a center owned by the same partner as purchase/visit proof.
    const rows = await this.dataSource.query(
      `
      SELECT 1
      FROM bookings b
      INNER JOIN dive_centers c ON c.id = b.dive_center_id AND c.deleted_at IS NULL
      WHERE b.user_id = $1::uuid
        AND c.owner_id = $2::uuid
        AND ${ReviewsService.bookingEligibleSqlAliased}
      LIMIT 1
      `,
      [userId, ownerId],
    );
    if (!rows.length) {
      throw new ForbiddenException(
        "Complete a booking with this shop's dive center before reviewing",
      );
    }
  }

  private async assertReviewableExists(
    reviewableType: ReviewableType,
    reviewableId: string,
  ): Promise<void> {
    let exists = false;
    switch (reviewableType) {
      case ReviewableType.dive_center:
        exists = !!(await this.diveCenterRepository.findOne({
          where: { id: reviewableId },
          select: ['id'],
        }));
        break;
      case ReviewableType.dive_site:
        exists = !!(await this.diveSiteRepository.findOne({
          where: { id: reviewableId },
          select: ['id'],
        }));
        break;
      case ReviewableType.shop:
        exists = !!(await this.shopRepository.findOne({
          where: { id: reviewableId },
          select: ['id'],
        }));
        break;
      case ReviewableType.instructor: {
        // Must be a real instructor affiliation — not any random user id.
        const instructor = await this.userRepository.findOne({
          where: { id: reviewableId },
          select: ['id', 'role'],
        });
        if (!instructor) {
          exists = false;
          break;
        }
        const role = String(instructor.role || '').toUpperCase();
        if (role.includes('INSTRUCTOR')) {
          exists = true;
          break;
        }
        const rosterHit = await this.diveCenterRepository
          .createQueryBuilder('c')
          .where('c.deleted_at IS NULL')
          .andWhere(':uid = ANY(c.instructor_ids)', { uid: reviewableId })
          .getCount();
        exists = rosterHit > 0;
        break;
      }
      default:
        throw new BadRequestException('Invalid reviewable type');
    }
    if (!exists) {
      throw new NotFoundException('Review target not found');
    }
  }

  private async toResponse(saved: ReviewEntity) {
    const user = await this.userRepository.findOne({
      where: { id: saved.userId },
    });
    const migrated = user ? await this.migrateAvatarIfNeeded(user) : null;
    return this.mapRow(saved, migrated);
  }

  private mapRow(r: ReviewEntity, u?: User | null) {
    const userName = u ? `${u.firstName} ${u.lastName}`.trim() : '';
    return {
      id: r.id,
      userId: r.userId,
      userName,
      userAvatarURL: this.signAvatar(u?.avatarUrl ?? null),
      reviewableType: r.reviewableType as ReviewableType,
      reviewableId: r.reviewableId,
      rating: r.rating,
      text: r.text,
      categories: r.categories ?? null,
      language: r.language,
      createdAt: r.createdAt,
      updatedAt: r.updatedAt,
    };
  }

  /**
   * Keep dive_sites / dive_centers / shops.average_rating + review_count in sync
   * with the reviews table.
   */
  private async recalculateAggregates(
    reviewableType: ReviewableType | string,
    reviewableId: string,
    knownRows?: ReviewEntity[],
  ) {
    const allRows =
      knownRows ??
      (await this.reviewRepository.find({
        where: {
          reviewableType: reviewableType as ReviewableType,
          reviewableId,
        },
        select: ['rating', 'text'],
      }));
    // Match public listReviews: GDPR-scrubbed bodies do not inflate ratings.
    const rows = allRows.filter((r) => r.text !== '[redacted-gdpr]');

    const reviewCount = rows.length;
    const averageRating =
      reviewCount === 0
        ? 0
        : Math.round(
            (rows.reduce((sum, r) => sum + Number(r.rating || 0), 0) / reviewCount) * 100,
          ) / 100;

    const needsUpdate = async (
      current: { average_rating?: unknown; review_count?: unknown } | null,
    ) => {
      if (!current) return false;
      const curCount = Number(current.review_count || 0);
      const curAvg = Math.round(Number(current.average_rating || 0) * 100) / 100;
      return curCount !== reviewCount || curAvg !== averageRating;
    };

    switch (reviewableType) {
      case ReviewableType.dive_center: {
        const current = await this.diveCenterRepository.findOne({
          where: { id: reviewableId },
          select: ['id', 'average_rating', 'review_count'],
        });
        if (await needsUpdate(current)) {
          await this.diveCenterRepository.update(
            { id: reviewableId },
            { average_rating: averageRating, review_count: reviewCount },
          );
        }
        break;
      }
      case ReviewableType.dive_site: {
        const current = await this.diveSiteRepository.findOne({
          where: { id: reviewableId },
          select: ['id', 'average_rating', 'review_count'],
        });
        if (await needsUpdate(current)) {
          await this.diveSiteRepository.update(
            { id: reviewableId },
            { average_rating: averageRating, review_count: reviewCount },
          );
        }
        break;
      }
      case ReviewableType.shop: {
        const current = await this.shopRepository.findOne({
          where: { id: reviewableId },
          select: ['id', 'average_rating', 'review_count'],
        });
        if (await needsUpdate(current)) {
          await this.shopRepository.update(
            { id: reviewableId },
            { average_rating: averageRating, review_count: reviewCount },
          );
        }
        break;
      }
      default:
        break;
    }
  }
}
