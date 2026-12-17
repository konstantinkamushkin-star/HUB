import {
  Injectable,
  BadRequestException,
  ForbiddenException,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Brackets, In, Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { FriendsService } from '../friends/friends.service';
import { FeedPost } from './entities/feed-post.entity';
import { FeedPostLike } from './entities/feed-post-like.entity';
import { FeedPostComment } from './entities/feed-post-comment.entity';
import { CreateFeedPostDto } from './dto/create-feed-post.dto';
import { DiveLogEntity } from '../dive-logs/entities/dive-log.entity';
import { DiveSiteEntity } from '../dive-sites/entities/dive-site.entity';
import { filterPublicMediaUrls } from '../common/media-url.util';
import {
  FeedPostStatus,
  UserAccountStatus,
  isDiveLogModerationPublic,
} from '../common/statuses';
import { serializeSocialUser } from '../auth/auth.service';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { extractPublicMediaName } from '../media/media-signed-url.util';
import { MediaService } from '../media/media.service';

const DEFAULT_FEED_LIMIT = 20;
const MAX_FEED_LIMIT = 50;

function encodeFeedCursor(post: FeedPost): string {
  return Buffer.from(
    `${post.createdAt.toISOString()}|${post.id}`,
    'utf8',
  ).toString('base64url');
}

function decodeFeedCursor(cursor: string): { t: Date; id: string } | null {
  try {
    const raw = Buffer.from(cursor, 'base64url').toString('utf8');
    const pipe = raw.lastIndexOf('|');
    if (pipe <= 0) {
      return null;
    }
    const iso = raw.slice(0, pipe);
    const id = raw.slice(pipe + 1);
    const t = new Date(iso);
    if (Number.isNaN(+t) || !id) {
      return null;
    }
    return { t, id };
  } catch {
    return null;
  }
}

@Injectable()
export class FeedService {
  private readonly logger = new Logger(FeedService.name);

  constructor(
    @InjectRepository(FeedPost)
    private readonly postRepository: Repository<FeedPost>,
    @InjectRepository(FeedPostLike)
    private readonly likeRepository: Repository<FeedPostLike>,
    @InjectRepository(FeedPostComment)
    private readonly commentRepository: Repository<FeedPostComment>,
    @InjectRepository(DiveLogEntity)
    private readonly diveLogRepository: Repository<DiveLogEntity>,
    @InjectRepository(DiveSiteEntity)
    private readonly diveSiteRepository: Repository<DiveSiteEntity>,
    private readonly friendsService: FriendsService,
    private readonly configService: ConfigService,
    private readonly mediaService: MediaService,
  ) {}

  private mediaSecret(): string {
    return resolveJwtSecret(this.configService);
  }

  private socialUser(user: User) {
    return serializeSocialUser(user, this.mediaSecret());
  }

  private async visibleAuthorIds(viewerId: string): Promise<string[]> {
    const friendIds = await this.friendsService.listFriendUserIds(viewerId);
    return [...new Set([viewerId, ...friendIds])];
  }

  private isPublishedFeedPost(post: FeedPost, author?: User | null): boolean {
    if (post.deletedAt) {
      return false;
    }
    if (post.moderationStatus !== FeedPostStatus.PUBLISHED) {
      return false;
    }
    if (!author) {
      return false;
    }
    if (author.deletedAt || author.accountStatus !== UserAccountStatus.ACTIVE) {
      return false;
    }
    return true;
  }

  private applyUnifiedFeedVisibility(
    qb: ReturnType<Repository<FeedPost>['createQueryBuilder']>,
    authorIds: string[],
  ) {
    qb.andWhere('p.deletedAt IS NULL');
    qb.andWhere('u.accountStatus = :activeStatus', {
      activeStatus: UserAccountStatus.ACTIVE,
    });
    qb.andWhere('u.deletedAt IS NULL');
    // Defense in depth: hide posts whose linked dive log was soft-deleted
    // (legacy rows before cascade soft-delete on dive log delete).
    qb.andWhere(
      `(p."diveLogId" IS NULL OR EXISTS (
        SELECT 1 FROM dive_logs dl
        WHERE dl.id = p."diveLogId" AND dl."deletedAt" IS NULL
      ))`,
    );
    qb.andWhere(
      new Brackets((outer) => {
        outer
          .where(
            new Brackets((friends) => {
              friends
                .where('p.userId IN (:...authorIds)', { authorIds })
                .andWhere('p.moderationStatus = :published', {
                  published: FeedPostStatus.PUBLISHED,
                });
            }),
          )
          .orWhere(
            new Brackets((discover) => {
              // Discover must honor public_profile — private authors stay friends-only.
              discover
                .where('p.userId NOT IN (:...authorIds)', { authorIds })
                .andWhere('p.moderationStatus = :published', {
                  published: FeedPostStatus.PUBLISHED,
                })
                .andWhere('u.publicProfile = true');
            }),
          );
      }),
    );
  }

  private async assertPostVisible(postId: string, viewerId: string) {
    const post = await this.postRepository.findOne({
      where: { id: postId },
      relations: ['user'],
    });
    if (!post) {
      throw new NotFoundException('Post not found');
    }
    if (!(await this.isLinkedDiveLogAlive(post))) {
      throw new NotFoundException('Post not found');
    }
    const allowed = await this.visibleAuthorIds(viewerId);
    if (!allowed.includes(post.userId)) {
      // Non-friends only see published posts from public profiles (same as unified feed).
      if (
        !this.isPublishedFeedPost(post, post.user) ||
        !post.user?.publicProfile
      ) {
        throw new ForbiddenException('Post not visible');
      }
    }
    return post;
  }

  /** False when the post links a deleted or admin-hidden dive log (treat as gone). */
  private async isLinkedDiveLogAlive(post: FeedPost): Promise<boolean> {
    if (!post.diveLogId) return true;
    const log = await this.diveLogRepository.findOne({
      where: { id: post.diveLogId },
    });
    return (
      !!log &&
      !log.deletedAt &&
      isDiveLogModerationPublic(log.moderationStatus)
    );
  }

  private async enrichPosts(posts: FeedPost[], viewerId: string) {
    if (posts.length === 0) {
      return [];
    }
    const ids = posts.map((p) => p.id);
    const likeRows = await this.likeRepository
      .createQueryBuilder('l')
      .select('l.postId', 'postId')
      .addSelect('COUNT(*)', 'cnt')
      .where('l.postId IN (:...ids)', { ids })
      .groupBy('l.postId')
      .getRawMany<{ postId: string; cnt: string }>();
    const commentRows = await this.commentRepository
      .createQueryBuilder('c')
      .innerJoin('c.user', 'cu')
      .select('c.postId', 'postId')
      .addSelect('COUNT(*)', 'cnt')
      .where('c.postId IN (:...ids)', { ids })
      .andWhere('c.deletedAt IS NULL')
      .andWhere('c.moderationStatus = :published', {
        published: FeedPostStatus.PUBLISHED,
      })
      .andWhere('cu.deletedAt IS NULL')
      .andWhere('cu.accountStatus = :activeStatus', {
        activeStatus: UserAccountStatus.ACTIVE,
      })
      .groupBy('c.postId')
      .getRawMany<{ postId: string; cnt: string }>();
    const myLikes = await this.likeRepository.find({
      where: { userId: viewerId, postId: In(ids) },
    });
    const likedSet = new Set(myLikes.map((l) => l.postId));
    const likeMap = new Map(
      likeRows.map((r) => [r.postId, parseInt(r.cnt, 10) || 0]),
    );
    const commentMap = new Map(
      commentRows.map((r) => [r.postId, parseInt(r.cnt, 10) || 0]),
    );
    return Promise.all(
      posts.map((p) =>
        this.serializePost(
          p,
          viewerId,
          likeMap.get(p.id) ?? 0,
          commentMap.get(p.id) ?? 0,
          likedSet.has(p.id),
        ),
      ),
    );
  }

  private async serializePost(
    post: FeedPost,
    viewerId: string,
    likeCount: number,
    commentCount: number,
    isLiked: boolean,
  ) {
    const user =
      post.user ??
      (await this.postRepository.manager.getRepository(User).findOne({
        where: { id: post.userId },
      }));
    if (!user) {
      throw new NotFoundException('Author not found');
    }
    let diveLog: Record<string, unknown> | null = null;
    if (post.diveLogId) {
      const linkedDiveLog = await this.diveLogRepository.findOne({
        where: { id: post.diveLogId },
      });
      // Only expose a dive log owned by the post author (blocks IDOR via foreign diveLogId).
      // Unpublished logs stay private — author may see their own draft payload;
      // friends / public-profile viewers must not get notes/metrics until published.
      // Admin-hidden / removed logs must not leak notes via feed attach (even to author
      // peers — author still sees the post shell without diveLog blob).
      const ownsLinked =
        !!linkedDiveLog &&
        linkedDiveLog.userId === post.userId &&
        !linkedDiveLog.deletedAt &&
        isDiveLogModerationPublic(linkedDiveLog.moderationStatus);
      const viewerIsAuthor = viewerId === post.userId;
      if (
        ownsLinked &&
        linkedDiveLog &&
        (linkedDiveLog.isPublished === true || viewerIsAuthor)
      ) {
        let diveSiteName: string | null = null;
        if (linkedDiveLog.diveSiteId) {
          const site = await this.diveSiteRepository.findOne({
            where: { id: linkedDiveLog.diveSiteId },
            select: ['name'],
          });
          diveSiteName = site?.name ?? null;
        }
        diveLog = {
          id: linkedDiveLog.id,
          userId: linkedDiveLog.userId,
          diveSiteId: linkedDiveLog.diveSiteId,
          diveSiteName,
          date: linkedDiveLog.date,
          startTime: linkedDiveLog.startTime,
          endTime: linkedDiveLog.endTime,
          duration: linkedDiveLog.duration,
          maxDepth: linkedDiveLog.maxDepth,
          averageDepth: linkedDiveLog.averageDepth,
          waterTemperature: linkedDiveLog.waterTemperature,
          visibility: linkedDiveLog.visibility,
          current: linkedDiveLog.current,
          diveType: linkedDiveLog.diveType,
          notes: linkedDiveLog.notes,
          photoUrls: Array.isArray(linkedDiveLog.photoUrls)
            ? linkedDiveLog.photoUrls
            : [],
          videoUrls: Array.isArray(linkedDiveLog.videoUrls)
            ? linkedDiveLog.videoUrls
            : [],
          fishSpecies: Array.isArray(linkedDiveLog.fishSpecies)
            ? linkedDiveLog.fishSpecies
            : [],
          isPublished: linkedDiveLog.isPublished,
          createdAt: linkedDiveLog.createdAt,
          updatedAt: linkedDiveLog.updatedAt,
        };
      }
    }
    return {
      id: post.id,
      userId: post.userId,
      user: this.socialUser(user),
      type: post.type,
      content: post.content,
      diveLogId: post.diveLogId,
      diveLog,
      photos: Array.isArray(post.photos) ? post.photos : [],
      videos: Array.isArray(post.videos) ? post.videos : [],
      likes: likeCount,
      comments: commentCount,
      isLiked,
      createdAt: post.createdAt,
      updatedAt: post.updatedAt,
    };
  }

  async listPostsForProfile(
    viewerId: string,
    profileUserId: string,
    limit = DEFAULT_FEED_LIMIT,
    cursor?: string | null,
  ) {
    const isSelf = viewerId === profileUserId;
    if (!isSelf) {
      const friends = await this.friendsService.listFriendUserIds(viewerId);
      if (!friends.includes(profileUserId)) {
        const profileUser = await this.postRepository.manager
          .getRepository(User)
          .findOne({ where: { id: profileUserId } });
        if (!profileUser?.publicProfile) {
          throw new ForbiddenException('Not allowed to view this profile feed');
        }
      }
    }
    const lim = Math.min(Math.max(limit, 1), MAX_FEED_LIMIT);
    const qb = this.postRepository
      .createQueryBuilder('p')
      .leftJoinAndSelect('p.user', 'u')
      .where('p.userId = :uid', { uid: profileUserId })
      .andWhere('p.deletedAt IS NULL')
      .andWhere(
        `(p."diveLogId" IS NULL OR EXISTS (
          SELECT 1 FROM dive_logs dl
          WHERE dl.id = p."diveLogId" AND dl."deletedAt" IS NULL
        ))`,
      )
      .orderBy('p.createdAt', 'DESC')
      .addOrderBy('p.id', 'DESC')
      .take(lim + 1);

    if (!isSelf) {
      qb.andWhere('p.moderationStatus = :published', {
        published: FeedPostStatus.PUBLISHED,
      });
    }

    if (cursor) {
      const c = decodeFeedCursor(cursor);
      if (c) {
        qb.andWhere(
          '(p.createdAt < :ct OR (p.createdAt = :ct AND p.id < :pid))',
          { ct: c.t, pid: c.id },
        );
      }
    }

    const rows = await qb.getMany();
    const hasMore = rows.length > lim;
    const slice = hasMore ? rows.slice(0, lim) : rows;
    const items = await this.enrichPosts(slice, viewerId);
    const nextCursor =
      hasMore && slice.length ? encodeFeedCursor(slice[slice.length - 1]) : null;
    return { items, hasMore, nextCursor };
  }

  private normalizeHashtag(raw?: string): string | null {
    if (!raw?.trim()) {
      return null;
    }
    let tag = raw.trim().toLowerCase();
    if (tag.startsWith('#')) {
      tag = tag.slice(1);
    }
    if (!/^[a-z][a-z0-9_]*$/.test(tag)) {
      return null;
    }
    return tag;
  }

  async listPosts(
    viewerId: string,
    limit = DEFAULT_FEED_LIMIT,
    cursor?: string | null,
    hashtag?: string,
  ) {
    const authorIds = await this.visibleAuthorIds(viewerId);
    const lim = Math.min(Math.max(limit, 1), MAX_FEED_LIMIT);
    const qb = this.postRepository
      .createQueryBuilder('p')
      .leftJoinAndSelect('p.user', 'u');
    this.applyUnifiedFeedVisibility(qb, authorIds);
    qb.orderBy('p.createdAt', 'DESC')
      .addOrderBy('p.id', 'DESC')
      .take(lim + 1);

    const tag = this.normalizeHashtag(hashtag);
    if (tag) {
      qb.andWhere('LOWER(p.content) LIKE :hashtagPat', {
        hashtagPat: `%#${tag}%`,
      });
    }

    if (cursor) {
      const c = decodeFeedCursor(cursor);
      if (c) {
        qb.andWhere(
          '(p.createdAt < :ct OR (p.createdAt = :ct AND p.id < :pid))',
          { ct: c.t, pid: c.id },
        );
      }
    }

    const rows = await qb.getMany();
    const hasMore = rows.length > lim;
    const slice = hasMore ? rows.slice(0, lim) : rows;
    const items = await this.enrichPosts(slice, viewerId);
    const nextCursor =
      hasMore && slice.length ? encodeFeedCursor(slice[slice.length - 1]) : null;
    return { items, hasMore, nextCursor };
  }

  async createPost(authorId: string, dto: CreateFeedPostDto) {
    if (dto.type === 'text' && !(dto.content?.trim()?.length)) {
      throw new BadRequestException('Text posts require content');
    }
    if (dto.type === 'dive' && !dto.diveLogId) {
      throw new BadRequestException('Dive posts require diveLogId');
    }
    if (dto.type === 'video' && !(dto.videos?.length)) {
      throw new BadRequestException('Video posts require videos');
    }
    if (dto.diveLogId) {
      const log = await this.diveLogRepository.findOne({
        where: { id: dto.diveLogId },
      });
      if (!log || log.deletedAt || log.userId !== authorId) {
        throw new ForbiddenException('diveLogId must be your own dive log');
      }
      if (log.isPublished !== true) {
        throw new BadRequestException(
          'Publish the dive log before attaching it to a feed post',
        );
      }
      if (!isDiveLogModerationPublic(log.moderationStatus)) {
        throw new BadRequestException(
          'Dive log is not available for feed posts',
        );
      }
    }
    // Public media only — same plant/erase guard as dive-log create.
    const photos = filterPublicMediaUrls(dto.photos);
    const videos = filterPublicMediaUrls(dto.videos);
    const row = this.postRepository.create({
      userId: authorId,
      type: dto.type,
      content: dto.content?.trim() || null,
      diveLogId: dto.diveLogId ?? null,
      photos,
      videos,
    });
    const saved = await this.postRepository.save(row);
    const post = await this.postRepository.findOne({
      where: { id: saved.id },
      relations: ['user'],
    });
    if (!post) {
      throw new NotFoundException('Post not found after create');
    }
    return this.serializePost(post, authorId, 0, 0, false);
  }

  async toggleLike(viewerId: string, postId: string) {
    const visible = await this.assertPostVisible(postId, viewerId);
    // Atomic-ish toggle: delete first; if nothing removed, insert (ignore unique race).
    // Author opted out — allow unlike of legacy rows, refuse new likes.
    const deleted = await this.likeRepository.delete({
      postId,
      userId: viewerId,
    });
    if (!deleted.affected) {
      if (!visible.likesEnabled) {
        throw new ForbiddenException('Likes are disabled on this post');
      }
      try {
        await this.likeRepository.insert({ postId, userId: viewerId });
      } catch (err) {
        const code = (err as { code?: string; driverError?: { code?: string } })
          ?.driverError?.code ?? (err as { code?: string })?.code;
        if (code !== '23505') {
          throw err;
        }
      }
    }
    const post = await this.postRepository.findOne({
      where: { id: postId },
      relations: ['user'],
    });
    if (!post) {
      throw new NotFoundException('Post not found');
    }
    const likeCount = await this.likeRepository.count({ where: { postId } });
    const commentCount = await this.commentRepository
      .createQueryBuilder('c')
      .innerJoin('c.user', 'cu')
      .where('c.postId = :postId', { postId })
      .andWhere('c.deletedAt IS NULL')
      .andWhere('c.moderationStatus = :published', {
        published: FeedPostStatus.PUBLISHED,
      })
      .andWhere('cu.deletedAt IS NULL')
      .andWhere('cu.accountStatus = :activeStatus', {
        activeStatus: UserAccountStatus.ACTIVE,
      })
      .getCount();
    const isLiked = !!(await this.likeRepository.findOne({
      where: { postId, userId: viewerId },
    }));
    return this.serializePost(post, viewerId, likeCount, commentCount, isLiked);
  }

  async listComments(viewerId: string, postId: string) {
    await this.assertPostVisible(postId, viewerId);
    const rows = await this.commentRepository
      .createQueryBuilder('c')
      .innerJoinAndSelect('c.user', 'u')
      .where('c.postId = :postId', { postId })
      .andWhere('c.deletedAt IS NULL')
      .andWhere('c.moderationStatus = :published', {
        published: FeedPostStatus.PUBLISHED,
      })
      .andWhere('u.deletedAt IS NULL')
      .andWhere('u.accountStatus = :activeStatus', {
        activeStatus: UserAccountStatus.ACTIVE,
      })
      .orderBy('c.createdAt', 'ASC')
      .getMany();
    return rows.map((c) => ({
      id: c.id,
      userId: c.userId,
      user: c.user ? this.socialUser(c.user) : undefined,
      postId: c.postId,
      content: c.content,
      createdAt: c.createdAt,
      updatedAt: c.updatedAt,
    }));
  }

  async addComment(viewerId: string, postId: string, content: string) {
    const visible = await this.assertPostVisible(postId, viewerId);
    if (!visible.commentsEnabled) {
      throw new ForbiddenException('Comments are disabled on this post');
    }
    const text = content.trim();
    if (!text) {
      throw new BadRequestException('Comment cannot be empty');
    }
    const row = this.commentRepository.create({
      postId,
      userId: viewerId,
      content: text,
    });
    const saved = await this.commentRepository.save(row);
    const full = await this.commentRepository.findOne({
      where: { id: saved.id },
      relations: ['user'],
    });
    if (!full || !full.user) {
      throw new NotFoundException('Comment not found after create');
    }
    return {
      id: full.id,
      userId: full.userId,
      user: this.socialUser(full.user),
      postId: full.postId,
      content: full.content,
      createdAt: full.createdAt,
      updatedAt: full.updatedAt,
    };
  }

  /**
   * Soft-delete own post. Clears media URL arrays + best-effort unlink so
   * deleted feed content is not left world-readable via /api/media/files/:name
   * (parity with dive-log softDeleteOwn).
   */
  async deletePost(viewerId: string, postId: string): Promise<{ ok: true }> {
    const post = await this.postRepository.findOne({ where: { id: postId } });
    if (!post || post.deletedAt) {
      throw new NotFoundException('Post not found');
    }
    if (post.userId !== viewerId) {
      throw new ForbiddenException('You can only delete your own posts');
    }
    const mediaUrls: Array<string | null | undefined> = [
      ...(post.photos ?? []),
      ...(post.videos ?? []),
    ];
    post.deletedAt = new Date();
    post.photos = [];
    post.videos = [];
    post.content = null;
    post.moderationStatus = FeedPostStatus.REMOVED;
    await this.postRepository.save(post);
    try {
      const safe = await this.collectUnreferencedPublicMedia(mediaUrls);
      await this.mediaService.bestEffortUnlinkPublicUrls(safe);
    } catch (e) {
      this.logger.warn(
        `deletePost media unlink failed for ${postId}: ${
          e instanceof Error ? e.message : String(e)
        }`,
      );
    }
    return { ok: true };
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
      const postCount = await this.postRepository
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
}
