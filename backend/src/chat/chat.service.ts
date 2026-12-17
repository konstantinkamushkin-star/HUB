import {
  HttpException,
  HttpStatus,
  Injectable,
  BadRequestException,
  ForbiddenException,
  Logger,
  NotFoundException,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { EventEmitter2 } from '@nestjs/event-emitter';
import { InjectDataSource, InjectRepository } from '@nestjs/typeorm';
import { DataSource, In, Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { FriendsService } from '../friends/friends.service';
import { BuddySearchService } from '../buddy-search/buddy-search.service';
import { NotificationsService } from '../notifications/notifications.service';
import { PushService } from '../push/push.service';
import { ChatConversation } from './entities/chat-conversation.entity';
import { ChatParticipant } from './entities/chat-participant.entity';
import { ChatMessageEntity } from './entities/chat-message.entity';
import { ChatPeerTypeDto, OpenChatDto } from './dto/open-chat.dto';
import { SendChatMessageDto } from './dto/send-chat-message.dto';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { withFreshPrivateMediaSignature } from '../media/media-signed-url.util';
import { MediaService } from '../media/media.service';
import { randomUUID } from 'crypto';

function pgDriverMeta(err: unknown): {
  code?: string;
  detail?: string;
  message?: string;
} {
  if (!err || typeof err !== 'object') {
    return {};
  }
  const d = (err as { driverError?: { code?: string; detail?: string; message?: string } })
    .driverError;
  return d ?? {};
}

/** Shown instead of admin/support staff real names in support threads (client-facing). */
export const CHAT_SUPPORT_DISPLAY_NAME = 'DiveHub Support';

const SUPPORT_CONVERSATION_KINDS = new Set([
  'CONTRIBUTION_SUPPORT',
  'APP_SUPPORT_TOPIC',
]);

const SUPPORT_STAFF_ROLES = [
  'SUPER_ADMIN',
  'ADMIN',
  'MODERATOR',
  'SUPPORT',
] as const;

/** Peer-facing label — never raw email (privacy / authz). */
function userPublicDisplayName(
  u: Pick<User, 'firstName' | 'lastName' | 'username'>,
): string {
  const full = `${u.firstName ?? ''} ${u.lastName ?? ''}`.trim();
  if (full) return full;
  const un = String(u.username ?? '').trim();
  if (un) return un;
  return 'Diver';
}

function senderDisplayName(
  senderType: string,
  senderId: string,
  userCache: Map<string, User>,
  centerCache: Map<string, DiveCenterEntity>,
  shopCache: Map<string, ShopEntity>,
): string {
  if (senderType === 'user') {
    const u = userCache.get(senderId);
    if (u) {
      return userPublicDisplayName(u);
    }
    return 'User';
  }
  if (senderType === 'dive_center') {
    return centerCache.get(senderId)?.name ?? 'Dive center';
  }
  if (senderType === 'shop') {
    return shopCache.get(senderId)?.name ?? 'Shop';
  }
  return 'Unknown';
}

function firstPhotoUrl(urls: string[] | null | undefined): string | null {
  if (!Array.isArray(urls) || urls.length === 0) {
    return null;
  }
  const first = urls[0];
  return typeof first === 'string' && first.trim() ? first.trim() : null;
}

function senderAvatarUrl(
  senderType: string,
  senderId: string,
  userCache: Map<string, User>,
  centerCache: Map<string, DiveCenterEntity>,
  shopCache: Map<string, ShopEntity>,
): string | null {
  if (senderType === 'user') {
    const url = userCache.get(senderId)?.avatarUrl;
    return url?.trim() ? url.trim() : null;
  }
  if (senderType === 'dive_center') {
    return firstPhotoUrl(centerCache.get(senderId)?.photo_urls);
  }
  if (senderType === 'shop') {
    return firstPhotoUrl(shopCache.get(senderId)?.photo_urls);
  }
  return null;
}

@Injectable()
export class ChatService {
  private readonly logger = new Logger(ChatService.name);

  constructor(
    @InjectRepository(ChatConversation)
    private readonly convRepository: Repository<ChatConversation>,
    @InjectRepository(ChatParticipant)
    private readonly participantRepository: Repository<ChatParticipant>,
    @InjectRepository(ChatMessageEntity)
    private readonly messageRepository: Repository<ChatMessageEntity>,
    @InjectRepository(User)
    private readonly userRepository: Repository<User>,
    @InjectRepository(DiveCenterEntity)
    private readonly diveCenterRepository: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private readonly shopRepository: Repository<ShopEntity>,
    private readonly friendsService: FriendsService,
    private readonly buddySearchService: BuddySearchService,
    private readonly eventEmitter: EventEmitter2,
    private readonly pushService: PushService,
    private readonly notificationsService: NotificationsService,
    private readonly configService: ConfigService,
    private readonly mediaService: MediaService,
    @InjectDataSource()
    private readonly dataSource: DataSource,
  ) {}

  private mediaSecret(): string {
    return resolveJwtSecret(this.configService);
  }

  private signMediaUrl(
    url: string | null | undefined,
    conversationId?: string | null,
  ): string | null {
    return withFreshPrivateMediaSignature(url, this.mediaSecret(), {
      conversationId: conversationId ?? undefined,
    });
  }

  /**
   * On-read: move legacy flat/public chat attachment files into
   * `user-media/chat/` and persist rewritten canonical URLs so HMAC-only
   * leaks close without waiting for a one-shot script. Disk move alone
   * (same canonical path) still locks GET via chat/ ACL.
   */
  private async migrateMessageAttachmentsOnRead(
    messages: ChatMessageEntity[],
  ): Promise<void> {
    for (const m of messages) {
      if (!m.attachments?.length) continue;
      const next: NonNullable<ChatMessageEntity['attachments']> = [];
      for (const att of m.attachments) {
        if (!att || typeof att !== 'object') {
          next.push(att);
          continue;
        }
        // On-read: never strip signatures before scoping — but do not pass an
        // owner (flat private avatars/certs must not be relocated into chat/).
        // Non-media / off-origin URLs return null — drop them from legacy rows.
        const scopedUrl =
          await this.mediaService.ensureChatScopedPrivateMedia(att.url);
        if (!scopedUrl) {
          continue;
        }
        let scopedThumb = att.thumbnailURL;
        if (att.thumbnailURL) {
          scopedThumb =
            (await this.mediaService.ensureChatScopedPrivateMedia(
              att.thumbnailURL,
            )) ?? undefined;
        }
        next.push({
          ...att,
          url: scopedUrl,
          ...(scopedThumb != null ? { thumbnailURL: scopedThumb } : {}),
        });
      }
      const before = JSON.stringify(m.attachments);
      const after = JSON.stringify(next);
      m.attachments = next;
      if (before === after) continue;
      try {
        await this.messageRepository.update(
          { id: m.id },
          { attachments: next },
        );
      } catch {
        // Best-effort persist; response still uses migrated in-memory URLs.
      }
    }
  }

  private isSupportConversationKind(kind: string | undefined): boolean {
    if (!kind) return false;
    return SUPPORT_CONVERSATION_KINDS.has(kind);
  }

  /** `app:<userId>:topic:<uuid>` from `ensureAppSupportTopicThread`. */
  private parseAppSupportTopicIdFromCanonicalKey(canonicalKey: string): string | null {
    const needle = ':topic:';
    const i = canonicalKey.indexOf(needle);
    if (i === -1) return null;
    const rest = canonicalKey.slice(i + needle.length).trim();
    return rest.length > 0 ? rest : null;
  }

  /** User IDs that count as “support staff” for depersonalization (env + roles). */
  private async resolveSupportStaffIds(userIds: string[]): Promise<Set<string>> {
    const uniq = [...new Set(userIds)].filter(Boolean);
    const out = new Set<string>();
    const envId = process.env.DIVE_SITE_SUPPORT_ADMIN_USER_ID?.trim();
    for (const id of uniq) {
      if (envId && id === envId) {
        out.add(id);
      }
    }
    if (!uniq.length) {
      return out;
    }
    const rows = await this.userRepository.find({
      where: { id: In(uniq) },
      select: ['id', 'role'],
    });
    for (const r of rows) {
      if (
        SUPPORT_STAFF_ROLES.includes(
          r.role as (typeof SUPPORT_STAFF_ROLES)[number],
        )
      ) {
        out.add(r.id);
      }
    }
    return out;
  }

  private async userIsSupportStaff(userId: string): Promise<boolean> {
    const s = await this.resolveSupportStaffIds([userId]);
    return s.has(userId);
  }

  private canonicalKey(
    peerType: ChatPeerTypeDto,
    userId: string,
    peerId: string,
  ): string {
    if (peerType === ChatPeerTypeDto.user) {
      const [a, b] = [userId, peerId].sort();
      return `uu:${a}:${b}`;
    }
    if (peerType === ChatPeerTypeDto.dive_center) {
      return `udc:${userId}:${peerId}`;
    }
    return `us:${userId}:${peerId}`;
  }

  private async assertParticipant(
    conversationId: string,
    userId: string,
  ): Promise<void> {
    const row = await this.participantRepository.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: userId,
      },
    });
    if (!row) {
      throw new ForbiddenException('Not a participant in this conversation');
    }
  }

  /**
   * Buddy-only USER_USER threads must not stay writable after the peer closes
   * their Find-buddy questionnaire (openConversation already enforces this at
   * create time; sendMessage must re-check).
   */
  private async assertUserUserMessagingStillAllowed(
    conversationId: string,
    userId: string,
  ): Promise<void> {
    const conv = await this.convRepository.findOne({
      where: { id: conversationId },
    });
    if (!conv || conv.kind !== 'USER_USER') {
      return;
    }

    const peers = await this.participantRepository.find({
      where: { conversationId, participantType: 'user' },
    });
    const peerId = peers
      .map((p) => p.participantId)
      .find((id) => id !== userId);
    if (!peerId) {
      return;
    }

    const friends = await this.friendsService.listFriendUserIds(userId);
    if (friends.includes(peerId)) {
      return;
    }

    const buddyOk = await this.buddySearchService.canMessageUser(
      userId,
      peerId,
    );
    if (!buddyOk) {
      throw new ForbiddenException(
        'This buddy chat is closed. You can only message accepted friends or divers with an open buddy form.',
      );
    }
  }

  /**
   * Ticket create may bind conversationId — only the reporter's own support
   * threads (APP_SUPPORT_TOPIC / CONTRIBUTION_SUPPORT) are allowed.
   */
  async assertUserOwnsSupportConversation(
    userId: string,
    conversationId: string,
  ): Promise<boolean> {
    const conv = await this.convRepository.findOne({
      where: { id: conversationId },
    });
    if (
      !conv ||
      (conv.kind !== 'APP_SUPPORT_TOPIC' &&
        conv.kind !== 'CONTRIBUTION_SUPPORT')
    ) {
      return false;
    }
    if (
      conv.kind === 'APP_SUPPORT_TOPIC' &&
      !String(conv.canonicalKey ?? '').startsWith(`app:${userId}:topic:`)
    ) {
      return false;
    }
    const row = await this.participantRepository.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: userId,
      },
    });
    return !!row;
  }

  private async resolvePeerTitle(
    peerType: ChatPeerTypeDto,
    peerId: string,
  ): Promise<string> {
    if (peerType === ChatPeerTypeDto.user) {
      const u = await this.userRepository.findOne({ where: { id: peerId } });
      if (!u) {
        throw new NotFoundException('User not found');
      }
      return userPublicDisplayName(u);
    }
    if (peerType === ChatPeerTypeDto.dive_center) {
      const c = await this.diveCenterRepository.findOne({ where: { id: peerId } });
      if (!c) {
        throw new NotFoundException('Dive center not found');
      }
      return c.name;
    }
    const s = await this.shopRepository.findOne({ where: { id: peerId } });
    if (!s) {
      throw new NotFoundException('Shop not found');
    }
    return s.name;
  }

  /**
   * Center/shop symbolic peers are not enough for inbox/push/reply (all user-scoped).
   * Also attach `owner_id` as a user participant so the business can see and answer.
   */
  private async ensureBusinessOwnerUserParticipant(
    conversationId: string,
    peerType: ChatPeerTypeDto.dive_center | ChatPeerTypeDto.shop | string,
    peerId: string,
    excludeUserId?: string,
  ): Promise<void> {
    let ownerId = '';
    if (peerType === ChatPeerTypeDto.dive_center || peerType === 'dive_center') {
      const c = await this.diveCenterRepository.findOne({ where: { id: peerId } });
      ownerId = String(c?.owner_id ?? '').trim();
    } else if (peerType === ChatPeerTypeDto.shop || peerType === 'shop') {
      const s = await this.shopRepository.findOne({ where: { id: peerId } });
      ownerId = String(s?.owner_id ?? '').trim();
    }
    if (!ownerId || (excludeUserId && ownerId === excludeUserId)) {
      return;
    }
    const existing = await this.participantRepository.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: ownerId,
      },
    });
    if (existing) return;
    try {
      await this.participantRepository.save(
        this.participantRepository.create({
          conversationId,
          participantType: 'user',
          participantId: ownerId,
          lastReadAt: null,
        }),
      );
    } catch (err: unknown) {
      const { code } = pgDriverMeta(err);
      // Concurrent open — unique PK means already attached.
      if (code !== '23505') {
        throw err;
      }
    }
  }

  /**
   * Maps DB/runtime errors to a client-safe HttpException.
   * PG detail / schema hints stay in server logs only (no info leak).
   */
  private failOpenConversation(err: unknown, logLabel: string): never {
    if (err instanceof HttpException) {
      throw err;
    }
    const { code, detail, message: drvMsg } = pgDriverMeta(err);
    const text =
      detail ||
      drvMsg ||
      (err instanceof Error ? err.message : String(err));
    this.logger.error(
      `${logLabel} code=${code}: ${text}`,
      err instanceof Error ? err.stack : undefined,
    );
    if (code === '42P01' || code === '42703') {
      throw new ServiceUnavailableException(
        'Chat is temporarily unavailable. Please try again later.',
      );
    }
    throw new HttpException(
      'Could not open conversation. Please try again later.',
      HttpStatus.INTERNAL_SERVER_ERROR,
    );
  }

  async openConversation(userId: string, dto: OpenChatDto) {
    if (dto.peerType === ChatPeerTypeDto.user) {
      if (dto.peerId === userId) {
        throw new BadRequestException('Cannot open a chat with yourself');
      }
      const friends = await this.friendsService.listFriendUserIds(userId);
      if (!friends.includes(dto.peerId)) {
        const buddyOk = await this.buddySearchService.canMessageUser(
          userId,
          dto.peerId,
        );
        if (!buddyOk) {
          throw new ForbiddenException(
            'You can only message accepted friends or divers with an open buddy form',
          );
        }
      }
    }

    await this.resolvePeerTitle(dto.peerType, dto.peerId);

    try {
      const key = this.canonicalKey(dto.peerType, userId, dto.peerId);
      let conv = await this.convRepository.findOne({ where: { canonicalKey: key } });

      if (!conv) {
        try {
          const kind =
            dto.peerType === ChatPeerTypeDto.user
              ? 'USER_USER'
              : dto.peerType === ChatPeerTypeDto.dive_center
                ? 'USER_DIVE_CENTER'
                : 'USER_SHOP';

          conv = this.convRepository.create({
            kind,
            canonicalKey: key,
            diveCenterId:
              dto.peerType === ChatPeerTypeDto.dive_center ? dto.peerId : null,
            shopId: dto.peerType === ChatPeerTypeDto.shop ? dto.peerId : null,
            bookingId: null,
          });
          await this.convRepository.save(conv);

          const rows: Partial<ChatParticipant>[] = [
            {
              conversationId: conv.id,
              participantType: 'user',
              participantId: userId,
              lastReadAt: new Date(),
            },
          ];

          if (dto.peerType === ChatPeerTypeDto.user) {
            rows.push({
              conversationId: conv.id,
              participantType: 'user',
              participantId: dto.peerId,
              lastReadAt: null,
            });
          } else if (dto.peerType === ChatPeerTypeDto.dive_center) {
            rows.push({
              conversationId: conv.id,
              participantType: 'dive_center',
              participantId: dto.peerId,
              lastReadAt: null,
            });
          } else {
            rows.push({
              conversationId: conv.id,
              participantType: 'shop',
              participantId: dto.peerId,
              lastReadAt: null,
            });
          }

          await this.participantRepository.save(
            rows.map((r) => this.participantRepository.create(r)),
          );
          // Owner must be a user participant or inbox/push/reply never reach them.
          if (dto.peerType !== ChatPeerTypeDto.user) {
            await this.ensureBusinessOwnerUserParticipant(
              conv.id,
              dto.peerType,
              dto.peerId,
              userId,
            );
          }
        } catch (err: unknown) {
          if (err instanceof HttpException) {
            throw err;
          }
          const { code, detail, message: drvMsg } = pgDriverMeta(err);
          const text =
            detail ||
            drvMsg ||
            (err instanceof Error ? err.message : String(err));
          this.logger.warn(
            `openConversation insert failed code=${code} msg=${text}`,
          );
          if (code === '23505') {
            conv = await this.convRepository.findOne({
              where: { canonicalKey: key },
            });
          } else if (code === '42P01' || code === '42703') {
            this.failOpenConversation(err, 'openConversation insert');
          }
          if (!conv) {
            this.failOpenConversation(err, 'openConversation insert');
          }
        }
      }

      if (!conv) {
        throw new ServiceUnavailableException(
          'Could not open conversation (race or inconsistent state). Retry.',
        );
      }

      // Heal legacy center/shop threads that only stored the symbolic peer.
      if (dto.peerType !== ChatPeerTypeDto.user) {
        await this.ensureBusinessOwnerUserParticipant(
          conv.id,
          dto.peerType,
          dto.peerId,
          userId,
        );
      }

      return await this.serializeConversation(conv.id, userId);
    } catch (e: unknown) {
      this.failOpenConversation(e, 'openConversation');
    }
  }

  private async unreadCountFor(
    conversationId: string,
    userId: string,
  ): Promise<number> {
    const me = await this.participantRepository.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: userId,
      },
    });
    const since = me?.lastReadAt ?? new Date(0);
    return this.messageRepository
      .createQueryBuilder('m')
      .where('m.conversationId = :cid', { cid: conversationId })
      .andWhere('m.createdAt > :since', { since })
      .andWhere('NOT (m.senderType = :ut AND m.senderId = :uid)', {
        ut: 'user',
        uid: userId,
      })
      .getCount();
  }

  private buildSerializedMessage(
    m: ChatMessageEntity,
    userCache: Map<string, User>,
    centerCache: Map<string, DiveCenterEntity>,
    shopCache: Map<string, ShopEntity>,
    mask?: {
      conversationKind: string;
      viewerUserId: string;
      staffIds: Set<string>;
    },
  ) {
    let senderName = senderDisplayName(
      m.senderType,
      m.senderId,
      userCache,
      centerCache,
      shopCache,
    );
    if (
      mask &&
      this.isSupportConversationKind(mask.conversationKind) &&
      m.senderType === 'user' &&
      mask.staffIds.has(m.senderId) &&
      !mask.staffIds.has(mask.viewerUserId)
    ) {
      senderName = CHAT_SUPPORT_DISPLAY_NAME;
    }
    const rawAvatar = senderAvatarUrl(
      m.senderType,
      m.senderId,
      userCache,
      centerCache,
      shopCache,
    );
    const attachments = (m.attachments ?? null)?.map((att) => ({
      ...att,
      url: this.signMediaUrl(att.url, m.conversationId) ?? att.url,
      ...(att.thumbnailURL
        ? {
            thumbnailURL:
              this.signMediaUrl(att.thumbnailURL, m.conversationId) ??
              att.thumbnailURL,
          }
        : {}),
    }));
    return {
      id: m.id,
      conversationId: m.conversationId,
      senderId: m.senderId,
      senderName,
      senderAvatarUrl: this.signMediaUrl(rawAvatar),
      content: m.content,
      messageType: m.messageType,
      attachments: attachments ?? null,
      location: null,
      isRead: true,
      createdAt: m.createdAt,
    };
  }

  private async pushRecipientUserIds(
    conversationId: string,
    excludeUserId: string,
  ): Promise<string[]> {
    const parts = await this.participantRepository.find({
      where: { conversationId },
    });
    const ids = new Set(
      parts
        .filter(
          (p) =>
            p.participantType === 'user' && p.participantId !== excludeUserId,
        )
        .map((p) => p.participantId),
    );
    // Safety net for legacy threads that never attached the owner as a user.
    for (const p of parts) {
      if (p.participantType === 'dive_center') {
        const c = await this.diveCenterRepository.findOne({
          where: { id: p.participantId },
        });
        const ownerId = String(c?.owner_id ?? '').trim();
        if (ownerId && ownerId !== excludeUserId) ids.add(ownerId);
      } else if (p.participantType === 'shop') {
        const s = await this.shopRepository.findOne({
          where: { id: p.participantId },
        });
        const ownerId = String(s?.owner_id ?? '').trim();
        if (ownerId && ownerId !== excludeUserId) ids.add(ownerId);
      }
    }
    return [...ids];
  }

  async serializeConversation(conversationId: string, viewerId: string) {
    await this.assertParticipant(conversationId, viewerId);

    const conv = await this.convRepository.findOne({
      where: { id: conversationId },
    });
    if (!conv) {
      throw new NotFoundException('Conversation not found');
    }

    const parts = await this.participantRepository.find({
      where: { conversationId },
    });

    const peerIds: string[] = [];
    let peerDisplayName =
      conv.kind === 'TRIP_GROUP' && conv.title?.trim()
        ? conv.title.trim()
        : 'Chat';
    let peerAvatarUrl: string | null = null;
    const peerUserIds: string[] = [];
    for (const p of parts) {
      if (p.participantType === 'user' && p.participantId !== viewerId) {
        peerUserIds.push(p.participantId);
      }
    }
    const staffIdsForPeer = await this.resolveSupportStaffIds([
      viewerId,
      ...peerUserIds,
    ]);
    const viewerIsStaff = staffIdsForPeer.has(viewerId);

    for (const p of parts) {
      if (p.participantType === 'user' && p.participantId !== viewerId) {
        peerIds.push(p.participantId);
        const u = await this.userRepository.findOne({
          where: { id: p.participantId },
        });
        if (u) {
          const raw = userPublicDisplayName(u);
          const peerIsStaff = staffIdsForPeer.has(p.participantId);
          if (
            this.isSupportConversationKind(conv.kind) &&
            peerIsStaff &&
            !viewerIsStaff
          ) {
            peerDisplayName = CHAT_SUPPORT_DISPLAY_NAME;
          } else {
            peerDisplayName = raw;
          }
          const avatar = u.avatarUrl?.trim();
          if (avatar) {
            peerAvatarUrl = avatar;
          }
        }
      } else if (p.participantType === 'dive_center') {
        peerIds.push(p.participantId);
        const c = await this.diveCenterRepository.findOne({
          where: { id: p.participantId },
        });
        if (c) {
          peerDisplayName = c.name;
          peerAvatarUrl = firstPhotoUrl(c.photo_urls);
        }
      } else if (p.participantType === 'shop') {
        peerIds.push(p.participantId);
        const s = await this.shopRepository.findOne({
          where: { id: p.participantId },
        });
        if (s) {
          peerDisplayName = s.name;
          peerAvatarUrl = firstPhotoUrl(s.photo_urls);
        }
      }
    }

    const last = await this.messageRepository.findOne({
      where: { conversationId },
      order: { createdAt: 'DESC' },
    });

    const userCache = new Map<string, User>();
    const centerCache = new Map<string, DiveCenterEntity>();
    const shopCache = new Map<string, ShopEntity>();

    let lastMessage = null;
    if (last) {
      if (last.senderType === 'user') {
        const u = await this.userRepository.findOne({
          where: { id: last.senderId },
        });
        if (u) {
          userCache.set(u.id, u);
        }
      } else if (last.senderType === 'dive_center') {
        const c = await this.diveCenterRepository.findOne({
          where: { id: last.senderId },
        });
        if (c) {
          centerCache.set(c.id, c);
        }
      } else if (last.senderType === 'shop') {
        const s = await this.shopRepository.findOne({
          where: { id: last.senderId },
        });
        if (s) {
          shopCache.set(s.id, s);
        }
      }
      const lastStaffIds = await this.resolveSupportStaffIds([
        viewerId,
        last.senderType === 'user' ? last.senderId : viewerId,
      ]);
      lastMessage = this.buildSerializedMessage(
        last,
        userCache,
        centerCache,
        shopCache,
        {
          conversationKind: conv.kind,
          viewerUserId: viewerId,
          staffIds: lastStaffIds,
        },
      );
    }

    const unreadCount = await this.unreadCountFor(conversationId, viewerId);

    const topicId =
      conv.kind === 'APP_SUPPORT_TOPIC'
        ? this.parseAppSupportTopicIdFromCanonicalKey(conv.canonicalKey)
        : null;

    const userParticipantCount = parts.filter(
      (p) => p.participantType === 'user',
    ).length;

    // Closed buddy threads stay readable in the inbox but are not writable
    // unless the peer is an accepted friend or still has an open buddy form.
    let canSendMessages = true;
    if (conv.kind === 'USER_USER') {
      const peerId = peerUserIds[0];
      if (peerId) {
        const friends = await this.friendsService.listFriendUserIds(viewerId);
        if (!friends.includes(peerId)) {
          canSendMessages = await this.buddySearchService.canMessageUser(
            viewerId,
            peerId,
          );
        }
      }
    }

    return {
      id: conv.id,
      participants: peerIds,
      peerDisplayName,
      peerAvatarUrl: this.signMediaUrl(peerAvatarUrl),
      diveCenterId: conv.diveCenterId,
      shopId: conv.shopId,
      bookingId: conv.bookingId,
      tripId: conv.tripId,
      title: conv.title,
      participantCount: userParticipantCount,
      lastMessage,
      unreadCount,
      createdAt: conv.createdAt,
      updatedAt: conv.updatedAt,
      kind: conv.kind,
      topicId,
      canSendMessages,
    };
  }

  /** Creates TRIP_GROUP chat for a group trip; returns conversation id. */
  async createTripGroupChat(
    tripId: string,
    title: string,
    memberUserIds: string[],
  ): Promise<string> {
    const uniq = [...new Set(memberUserIds)].filter(Boolean);
    if (uniq.length < 1) {
      throw new BadRequestException('At least one member required');
    }

    const key = `trip:${tripId}`;
    let conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
    if (conv) {
      return conv.id;
    }

    conv = this.convRepository.create({
      kind: 'TRIP_GROUP',
      canonicalKey: key,
      diveCenterId: null,
      shopId: null,
      bookingId: null,
      tripId,
      title: title.slice(0, 255),
    });
    await this.convRepository.save(conv);

    const rows = uniq.map((uid, i) =>
      this.participantRepository.create({
        conversationId: conv!.id,
        participantType: 'user',
        participantId: uid,
        lastReadAt: i === 0 ? new Date() : null,
      }),
    );
    await this.participantRepository.save(rows);
    return conv.id;
  }

  async addUserToTripGroupChat(
    conversationId: string,
    userId: string,
  ): Promise<void> {
    const existing = await this.participantRepository.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: userId,
      },
    });
    if (existing) {
      return;
    }
    await this.participantRepository.save(
      this.participantRepository.create({
        conversationId,
        participantType: 'user',
        participantId: userId,
        lastReadAt: null,
      }),
    );
  }

  /** Remove a user from a trip group chat (leave / organizer kick). Idempotent. */
  async removeUserFromTripGroupChat(
    conversationId: string,
    userId: string,
  ): Promise<void> {
    await this.participantRepository.delete({
      conversationId,
      participantType: 'user',
      participantId: userId,
    });
  }

  /** Resolve marketplace / group trip chat by `canonicalKey = trip:{tripId}`. */
  async findTripGroupConversationId(tripId: string): Promise<string | null> {
    const key = `trip:${tripId}`;
    const conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
    return conv?.id ?? null;
  }

  async listConversations(userId: string) {
    const rows = await this.participantRepository
      .createQueryBuilder('p')
      .innerJoinAndSelect('p.conversation', 'c')
      .where('p.participantType = :t', { t: 'user' })
      .andWhere('p.participantId = :uid', { uid: userId })
      .orderBy('c.updatedAt', 'DESC')
      .getMany();

    const out = [];
    for (const row of rows) {
      out.push(await this.serializeConversation(row.conversationId, userId));
    }
    return out;
  }

  async listMessages(
    userId: string,
    conversationId: string,
    options?: {
      beforeMessageId?: string;
      limit?: number;
      markRead?: boolean;
    },
  ) {
    await this.assertParticipant(conversationId, userId);

    const conv = await this.convRepository.findOne({
      where: { id: conversationId },
    });

    const limit = Math.min(Math.max(options?.limit ?? 40, 1), 100);
    const markRead = options?.markRead ?? options?.beforeMessageId == null;

    if (markRead) {
      await this.participantRepository.update(
        {
          conversationId,
          participantType: 'user',
          participantId: userId,
        },
        { lastReadAt: new Date() },
      );
    }

    const qb = this.messageRepository
      .createQueryBuilder('m')
      .where('m.conversationId = :cid', { cid: conversationId });

    if (options?.beforeMessageId) {
      const anchor = await this.messageRepository.findOne({
        where: { id: options.beforeMessageId, conversationId },
      });
      if (!anchor) {
        throw new NotFoundException('Message not found');
      }
      qb.andWhere(
        '(m.createdAt < :ct OR (m.createdAt = :ct AND m.id < :mid))',
        { ct: anchor.createdAt, mid: anchor.id },
      );
    }

    qb.orderBy('m.createdAt', 'DESC')
      .addOrderBy('m.id', 'DESC')
      .take(limit + 1);

    const rows = await qb.getMany();
    const hasMore = rows.length > limit;
    const page = hasMore ? rows.slice(0, limit) : rows;
    page.reverse();

    const userCache = new Map<string, User>();
    const centerCache = new Map<string, DiveCenterEntity>();
    const shopCache = new Map<string, ShopEntity>();

    const userIds = new Set(
      page.filter((m) => m.senderType === 'user').map((m) => m.senderId),
    );
    const centerIds = new Set(
      page.filter((m) => m.senderType === 'dive_center').map((m) => m.senderId),
    );
    const shopIds = new Set(
      page.filter((m) => m.senderType === 'shop').map((m) => m.senderId),
    );

    if (userIds.size) {
      const users = await this.userRepository.find({
        where: { id: In([...userIds]) },
      });
      for (const u of users) {
        userCache.set(u.id, u);
      }
    }
    if (centerIds.size) {
      const centers = await this.diveCenterRepository.find({
        where: { id: In([...centerIds]) },
      });
      for (const c of centers) {
        centerCache.set(c.id, c);
      }
    }
    if (shopIds.size) {
      const shops = await this.shopRepository.find({
        where: { id: In([...shopIds]) },
      });
      for (const s of shops) {
        shopCache.set(s.id, s);
      }
    }

    const staffIdsForPage = await this.resolveSupportStaffIds([
      userId,
      ...page.filter((m) => m.senderType === 'user').map((m) => m.senderId),
    ]);
    const mask =
      conv && this.isSupportConversationKind(conv.kind)
        ? {
            conversationKind: conv.kind,
            viewerUserId: userId,
            staffIds: staffIdsForPage,
          }
        : undefined;

    // Migrate legacy flat / public attachment bytes into chat/ (cid+JWT) on read.
    await this.migrateMessageAttachmentsOnRead(page);

    const messages = page.map((m) =>
      this.buildSerializedMessage(
        m,
        userCache,
        centerCache,
        shopCache,
        mask,
      ),
    );
    const nextBefore =
      hasMore && page.length ? (page[0] as ChatMessageEntity).id : null;
    return { messages, hasMore, nextBefore };
  }

  async sendMessage(userId: string, dto: SendChatMessageDto) {
    await this.assertParticipant(dto.conversationId, userId);
    await this.assertUserUserMessagingStillAllowed(dto.conversationId, userId);

    const type = dto.messageType ?? 'text';
    let content = (dto.content ?? '').trim();
    const attachments = dto.attachments?.length
      ? await Promise.all(
          dto.attachments.map(async (att) => {
            // Keep signed query (uid/cid) for ownership proof; strip only after.
            // Never fall back to raw/off-origin URLs — that planted Coil exfil hosts.
            const url = await this.mediaService.ensureChatScopedPrivateMedia(
              att.url,
              {
                ownerUserId: userId,
                conversationId: dto.conversationId,
              },
            );
            if (!url) {
              throw new BadRequestException(
                'Chat attachments must be DiveHub media URLs',
              );
            }
            let thumbnailURL: string | undefined;
            if (att.thumbnailURL) {
              const thumb =
                await this.mediaService.ensureChatScopedPrivateMedia(
                  att.thumbnailURL,
                  {
                    ownerUserId: userId,
                    conversationId: dto.conversationId,
                  },
                );
              if (!thumb) {
                throw new BadRequestException(
                  'Chat attachment thumbnails must be DiveHub media URLs',
                );
              }
              thumbnailURL = thumb;
            }
            return { ...att, url, thumbnailURL };
          }),
        )
      : null;

    if (type === 'photo' || type === 'voice') {
      if (!attachments?.length) {
        throw new BadRequestException(
          type === 'photo'
            ? 'Photo messages require attachments'
            : 'Voice messages require attachments',
        );
      }
      if (!content) {
        content = ' ';
      }
    } else if (type === 'text') {
      if (!content) {
        throw new BadRequestException('Empty message');
      }
    } else {
      throw new BadRequestException('Unsupported message type');
    }

    const row = this.messageRepository.create({
      conversationId: dto.conversationId,
      senderType: 'user',
      senderId: userId,
      content,
      messageType: type,
      attachments,
    });

    try {
      const saved = await this.messageRepository.save(row);

      const u = await this.userRepository.findOne({ where: { id: userId } });
      const userCache = new Map<string, User>();
      if (u) {
        userCache.set(u.id, u);
      }
      const conv = await this.convRepository.findOne({
        where: { id: dto.conversationId },
      });
      // Heal legacy center/shop threads so the owner can list/reply after this message.
      if (conv?.diveCenterId) {
        await this.ensureBusinessOwnerUserParticipant(
          dto.conversationId,
          ChatPeerTypeDto.dive_center,
          String(conv.diveCenterId),
          userId,
        );
      } else if (conv?.shopId) {
        await this.ensureBusinessOwnerUserParticipant(
          dto.conversationId,
          ChatPeerTypeDto.shop,
          String(conv.shopId),
          userId,
        );
      }
      const staffIdsSend = await this.resolveSupportStaffIds([userId]);
      const serialized = this.buildSerializedMessage(
        saved,
        userCache,
        new Map(),
        new Map(),
        conv && this.isSupportConversationKind(conv.kind)
          ? {
              conversationKind: conv.kind,
              viewerUserId: userId,
              staffIds: staffIdsSend,
            }
          : undefined,
      );
      const pushSenderTitle =
        conv &&
        this.isSupportConversationKind(conv.kind) &&
        staffIdsSend.has(userId)
          ? CHAT_SUPPORT_DISPLAY_NAME
          : serialized.senderName;

      try {
        this.eventEmitter.emit('chat.message', {
          conversationId: dto.conversationId,
          message: serialized,
        });
      } catch (emitErr) {
        this.logger.warn(
          `chat.message emit failed: ${emitErr instanceof Error ? emitErr.message : String(emitErr)}`,
        );
      }

      try {
        const recipients = await this.pushRecipientUserIds(
          dto.conversationId,
          userId,
        );
        const preview =
          type === 'photo'
            ? '📷 Photo'
            : type === 'voice'
              ? '🎤 Voice'
              : (serialized.content ?? '').slice(0, 120);
        try {
          await this.pushService.notifyUsers(
            recipients,
            pushSenderTitle,
            preview,
            {
              conversationId: dto.conversationId,
              type: 'message',
              actionUrl: `divehub://chat?conversationId=${dto.conversationId}`,
            },
          );
        } catch (pushErr) {
          this.logger.warn(
            `Chat push notify failed (message was saved): ${pushErr instanceof Error ? pushErr.message : String(pushErr)}`,
          );
        }
        for (const rid of recipients) {
          await this.notificationsService.createForUser(rid, {
            type: 'message',
            title: pushSenderTitle,
            message: preview,
            icon: 'message',
            actionUrl: `divehub://chat?conversationId=${dto.conversationId}`,
          });
        }
      } catch (sideErr) {
        this.logger.warn(
          `Chat post-save notify failed (message was saved): ${sideErr instanceof Error ? sideErr.message : String(sideErr)}`,
        );
      }

      return serialized;
    } catch (e: unknown) {
      if (e instanceof HttpException) {
        throw e;
      }
      const { code, detail, message: drvMsg } = pgDriverMeta(e);
      const text =
        detail ||
        drvMsg ||
        (e instanceof Error ? e.message : String(e));
      this.logger.error(
        `sendMessage failed code=${code}: ${text}`,
        e instanceof Error ? e.stack : undefined,
      );
      if (
        code === '22021' ||
        code === '22P05' ||
        /encoding|UTF8|character/i.test(text)
      ) {
        throw new BadRequestException(
          'Message could not be saved due to an encoding error. Please try again.',
        );
      }
      throw new HttpException(
        'Could not send message. Please try again later.',
        HttpStatus.INTERNAL_SERVER_ERROR,
      );
    }
  }

  private async resolveSupportAdminUserId(): Promise<string | null> {
    const envId = process.env.DIVE_SITE_SUPPORT_ADMIN_USER_ID?.trim();
    if (envId && /^[0-9a-f-]{36}$/i.test(envId)) {
      const u = await this.userRepository.findOne({ where: { id: envId } });
      if (u) return u.id;
    }
    const row = await this.userRepository
      .createQueryBuilder('u')
      .where('u.role IN (:...roles)', { roles: ['SUPER_ADMIN', 'ADMIN'] })
      .orderBy('u.role', 'DESC')
      .take(1)
      .getOne();
    return row?.id ?? null;
  }

  contributionConversationCanonicalKey(contributionId: string): string {
    return `dsc:${contributionId}`;
  }

  async findContributionConversationId(
    contributionId: string,
  ): Promise<string | null> {
    const key = this.contributionConversationCanonicalKey(contributionId);
    const conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
    return conv?.id ?? null;
  }

  /**
   * Добавляет в тред админа, открывшего панель, чтобы он мог пользоваться GET/POST `/api/chat/...`.
   * Иначе участники только автор заявки и служебный support user из env.
   */
  async ensureContributionSupportPanelAdmin(
    conversationId: string,
    panelAdminUserId: string,
  ): Promise<void> {
    const conv = await this.convRepository.findOne({
      where: { id: conversationId },
    });
    if (
      !conv ||
      (conv.kind !== 'CONTRIBUTION_SUPPORT' &&
        conv.kind !== 'APP_SUPPORT_TOPIC')
    ) {
      throw new NotFoundException('Conversation not found');
    }
    const existing = await this.participantRepository.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: panelAdminUserId,
      },
    });
    if (existing) {
      return;
    }
    await this.participantRepository.save(
      this.participantRepository.create({
        conversationId,
        participantType: 'user',
        participantId: panelAdminUserId,
        lastReadAt: null,
      }),
    );
  }

  /**
   * Чат пользователь ↔ админ по заявке на дайв-сайт (без «друзей»).
   */
  async openContributionSupportChat(
    userId: string,
    contributionId: string,
  ) {
    const rows: { submitter_user_id: string }[] = await this.dataSource.query(
      `SELECT submitter_user_id FROM dive_site_contributions WHERE id = $1`,
      [contributionId],
    );
    if (!rows.length) {
      throw new NotFoundException('Contribution not found');
    }
    if (rows[0].submitter_user_id !== userId) {
      throw new ForbiddenException('Not your contribution');
    }
    const supportId = await this.resolveSupportAdminUserId();
    if (!supportId) {
      throw new ServiceUnavailableException(
        'No support admin user (set DIVE_SITE_SUPPORT_ADMIN_USER_ID or ensure an ADMIN/SUPER_ADMIN exists).',
      );
    }
    await this.ensureContributionSupportThread(userId, contributionId, supportId);
    const cid = await this.findContributionConversationId(contributionId);
    if (!cid) {
      throw new ServiceUnavailableException('Could not open contribution chat.');
    }
    return this.serializeConversation(cid, userId);
  }

  async ensureContributionSupportThread(
    submitterUserId: string,
    contributionId: string,
    supportUserId?: string,
  ): Promise<string | null> {
    const supportId = supportUserId ?? (await this.resolveSupportAdminUserId());
    if (!supportId) {
      this.logger.warn('ensureContributionSupportThread: no support admin');
      return null;
    }
    const key = this.contributionConversationCanonicalKey(contributionId);
    let conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
    if (conv) {
      return conv.id;
    }
    try {
      conv = this.convRepository.create({
        kind: 'CONTRIBUTION_SUPPORT',
        canonicalKey: key,
        diveCenterId: null,
        shopId: null,
        bookingId: null,
      });
      await this.convRepository.save(conv);
      await this.participantRepository.save([
        this.participantRepository.create({
          conversationId: conv.id,
          participantType: 'user',
          participantId: submitterUserId,
          lastReadAt: new Date(),
        }),
        this.participantRepository.create({
          conversationId: conv.id,
          participantType: 'user',
          participantId: supportId,
          lastReadAt: null,
        }),
      ]);
      const welcome =
        'Здравствуйте! Этот чат для уточнений по вашей заявке на дайв-сайт. Напишите, если нужна помощь.';
      const msg = this.messageRepository.create({
        conversationId: conv.id,
        senderType: 'user',
        senderId: supportId,
        content: welcome,
        messageType: 'text',
        attachments: null,
      });
      await this.messageRepository.save(msg);
      await this.deliverChatPushAndInboxForMessage(
        conv.id,
        supportId,
        welcome,
        CHAT_SUPPORT_DISPLAY_NAME,
      );
    } catch (err: unknown) {
      const { code } = pgDriverMeta(err);
      if (code === '23505') {
        conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
        if (conv?.id) return conv.id;
      }
      this.logger.warn(
        `ensureContributionSupportThread failed: ${err instanceof Error ? err.message : String(err)}`,
      );
      throw new ServiceUnavailableException(
        'Could not create contribution support thread',
      );
    }
    return conv!.id;
  }

  appSupportTopicCanonicalKey(userId: string, topicId: string): string {
    return `app:${userId}:topic:${topicId}`;
  }

  /**
   * Общая поддержка приложения: отдельный тред на тему (новая тема = новый topicId).
   */
  async ensureAppSupportTopicThread(
    userId: string,
    topicId: string,
    title?: string | null,
    supportUserId?: string,
  ): Promise<string | null> {
    const supportId = supportUserId ?? (await this.resolveSupportAdminUserId());
    if (!supportId) {
      this.logger.warn('ensureAppSupportTopicThread: no support admin');
      return null;
    }
    const key = this.appSupportTopicCanonicalKey(userId, topicId);
    let conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
    if (conv) {
      return conv.id;
    }
    try {
      conv = this.convRepository.create({
        kind: 'APP_SUPPORT_TOPIC',
        canonicalKey: key,
        diveCenterId: null,
        shopId: null,
        bookingId: null,
      });
      await this.convRepository.save(conv);
      await this.participantRepository.save([
        this.participantRepository.create({
          conversationId: conv.id,
          participantType: 'user',
          participantId: userId,
          lastReadAt: new Date(),
        }),
        this.participantRepository.create({
          conversationId: conv.id,
          participantType: 'user',
          participantId: supportId,
          lastReadAt: null,
        }),
      ]);
      const t = title?.trim();
      const welcome = t
        ? `${t}\n\nНапишите здесь детали — команда поддержки ответит в этом чате.`
        : 'Здравствуйте! Опишите проблему или вопрос — ответит команда поддержки.';
      const msg = this.messageRepository.create({
        conversationId: conv.id,
        senderType: 'user',
        senderId: supportId,
        content: welcome,
        messageType: 'text',
        attachments: null,
      });
      await this.messageRepository.save(msg);
      await this.deliverChatPushAndInboxForMessage(
        conv.id,
        supportId,
        welcome,
        CHAT_SUPPORT_DISPLAY_NAME,
      );
    } catch (err: unknown) {
      const { code } = pgDriverMeta(err);
      if (code === '23505') {
        conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
        if (conv?.id) return conv.id;
      }
      this.logger.warn(
        `ensureAppSupportTopicThread failed: ${err instanceof Error ? err.message : String(err)}`,
      );
      throw new ServiceUnavailableException(
        'Could not create app support topic thread',
      );
    }
    return conv!.id;
  }

  async openAppSupportTopicChat(
    userId: string,
    topicId?: string,
    title?: string | null,
  ) {
    const tid = topicId ?? randomUUID();
    const supportId = await this.resolveSupportAdminUserId();
    if (!supportId) {
      throw new ServiceUnavailableException(
        'No support admin user (set DIVE_SITE_SUPPORT_ADMIN_USER_ID or ensure an ADMIN/SUPER_ADMIN exists).',
      );
    }
    await this.ensureAppSupportTopicThread(userId, tid, title, supportId);
    const key = this.appSupportTopicCanonicalKey(userId, tid);
    const conv = await this.convRepository.findOne({ where: { canonicalKey: key } });
    if (!conv) {
      throw new ServiceUnavailableException('Could not open app support topic chat.');
    }
    return {
      ...(await this.serializeConversation(conv.id, userId)),
      topicId: tid,
    };
  }

  /**
   * Сообщение от модератора о результате рассмотрения — попадает в ленту чата и в пуш как обычное сообщение.
   */
  async postContributionReviewMessage(
    contributionId: string,
    reviewerUserId: string,
    outcome: 'approved' | 'rejected',
    rejectionReason?: string | null,
  ): Promise<boolean> {
    const cid = await this.findContributionConversationId(contributionId);
    if (!cid) {
      return false;
    }
    await this.assertParticipant(cid, reviewerUserId);
    const text =
      outcome === 'approved'
        ? '✅ Ваша заявка по дайв-сайту одобрена.'
        : `❌ Заявка отклонена.${rejectionReason ? ` ${rejectionReason}` : ''}`;
    const row = this.messageRepository.create({
      conversationId: cid,
      senderType: 'user',
      senderId: reviewerUserId,
      content: text,
      messageType: 'text',
      attachments: null,
    });
    const saved = await this.messageRepository.save(row);
    const u = await this.userRepository.findOne({ where: { id: reviewerUserId } });
    const userCache = new Map<string, User>();
    if (u) userCache.set(u.id, u);
    const parts = await this.participantRepository.find({
      where: { conversationId: cid },
    });
    const userPartIds = parts
      .filter((p) => p.participantType === 'user')
      .map((p) => p.participantId);
    const staffIdsReview = await this.resolveSupportStaffIds(userPartIds);
    const submitterViewer =
      userPartIds.find((id) => !staffIdsReview.has(id)) ?? userPartIds[0];
    const serialized = this.buildSerializedMessage(
      saved,
      userCache,
      new Map(),
      new Map(),
      {
        conversationKind: 'CONTRIBUTION_SUPPORT',
        viewerUserId: submitterViewer,
        staffIds: staffIdsReview,
      },
    );
    try {
      this.eventEmitter.emit('chat.message', {
        conversationId: cid,
        message: serialized,
      });
    } catch (emitErr) {
      this.logger.warn(
        `chat.message emit failed: ${emitErr instanceof Error ? emitErr.message : String(emitErr)}`,
      );
    }
    await this.deliverChatPushAndInboxForMessage(
      cid,
      reviewerUserId,
      text,
      CHAT_SUPPORT_DISPLAY_NAME,
    );
    return true;
  }

  /**
   * Inbox живых чатов «Поддержка» (APP_SUPPORT_TOPIC) для админ-панели.
   */
  async listAppSupportInboxForAdmin(limit = 80): Promise<
    Array<{
      conversationId: string;
      customerUserId: string | null;
      customerName: string | null;
      customerEmail: string | null;
      lastMessagePreview: string | null;
      lastMessageAt: string | null;
      updatedAt: string;
      topicId: string | null;
    }>
  > {
    const take = Math.min(Math.max(limit, 1), 200);
    const convs = await this.convRepository.find({
      where: { kind: 'APP_SUPPORT_TOPIC' },
      order: { updatedAt: 'DESC' },
      take,
    });
    if (!convs.length) return [];

    const convIds = convs.map((c) => c.id);
    const parts = await this.participantRepository.find({
      where: { conversationId: In(convIds), participantType: 'user' },
    });
    const allUserIds = [...new Set(parts.map((p) => p.participantId))];
    const staffIds = await this.resolveSupportStaffIds(allUserIds);
    const users =
      allUserIds.length > 0
        ? await this.userRepository.find({ where: { id: In(allUserIds) } })
        : [];
    const userById = new Map(users.map((u) => [u.id, u]));

    const lastByConv = new Map<string, ChatMessageEntity>();
    for (const cid of convIds) {
      const last = await this.messageRepository.findOne({
        where: { conversationId: cid },
        order: { createdAt: 'DESC' },
      });
      if (last) lastByConv.set(cid, last);
    }

    return convs.map((conv) => {
      const userParts = parts.filter((p) => p.conversationId === conv.id);
      const customerPart =
        userParts.find((p) => !staffIds.has(p.participantId)) ?? null;
      const customer = customerPart
        ? userById.get(customerPart.participantId) ?? null
        : null;
      const last = lastByConv.get(conv.id) ?? null;
      const name = customer ? userPublicDisplayName(customer) : null;
      return {
        conversationId: conv.id,
        customerUserId: customer?.id ?? null,
        customerName: name,
        customerEmail: customer?.email ?? null,
        lastMessagePreview: last?.content?.slice(0, 160) ?? null,
        lastMessageAt: last?.createdAt?.toISOString?.() ?? null,
        updatedAt: conv.updatedAt.toISOString(),
        topicId: this.parseAppSupportTopicIdFromCanonicalKey(conv.canonicalKey),
      };
    });
  }

  async openAppSupportConversationForAdmin(
    conversationId: string,
    panelAdminUserId: string,
  ): Promise<{
    conversationId: string;
    deepLink: string;
    customerName: string | null;
    customerEmail: string | null;
  }> {
    const conv = await this.convRepository.findOne({
      where: { id: conversationId },
    });
    if (!conv || conv.kind !== 'APP_SUPPORT_TOPIC') {
      throw new NotFoundException('Support conversation not found');
    }
    await this.ensureContributionSupportPanelAdmin(
      conversationId,
      panelAdminUserId,
    );

    const parts = await this.participantRepository.find({
      where: { conversationId, participantType: 'user' },
    });
    const staffIds = await this.resolveSupportStaffIds(
      parts.map((p) => p.participantId),
    );
    const customerPart =
      parts.find((p) => !staffIds.has(p.participantId)) ?? null;
    const customer = customerPart
      ? await this.userRepository.findOne({
          where: { id: customerPart.participantId },
        })
      : null;
    const name = customer ? userPublicDisplayName(customer) : null;

    return {
      conversationId,
      deepLink: `divehub://chat?conversationId=${conversationId}`,
      customerName: name,
      customerEmail: customer?.email ?? null,
    };
  }

  private async deliverChatPushAndInboxForMessage(
    conversationId: string,
    senderUserId: string,
    preview: string,
    senderNameOverride?: string,
  ): Promise<void> {
    try {
      const recipients = await this.pushRecipientUserIds(
        conversationId,
        senderUserId,
      );
      const u = await this.userRepository.findOne({ where: { id: senderUserId } });
      const title =
        senderNameOverride ??
        (u ? userPublicDisplayName(u) : 'DiveHub');
      const body = preview.slice(0, 120);
      await this.pushService.notifyUsers(recipients, title, body, {
        conversationId,
        type: 'message',
        actionUrl: `divehub://chat?conversationId=${conversationId}`,
      });
      for (const rid of recipients) {
        await this.notificationsService.createForUser(rid, {
          type: 'message',
          title,
          message: body,
          icon: 'message',
          actionUrl: `divehub://chat?conversationId=${conversationId}`,
        });
      }
    } catch (e) {
      this.logger.warn(
        `deliverChatPushAndInboxForMessage failed: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
  }
}
