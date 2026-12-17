import {
  Injectable,
  BadRequestException,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { EntityManager, Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { Friendship } from './entities/friendship.entity';
import { SendFriendRequestDto } from './dto/send-friend-request.dto';
import { NotificationsService } from '../notifications/notifications.service';
import { PushService } from '../push/push.service';
import {
  serializeSocialUser,
  type UserSocialPrivateFields,
} from '../auth/auth.service';
import { resolveJwtSecret } from '../auth/jwt-secret.util';

function userDisplayName(u: User): string {
  const fn = (u.firstName ?? '').trim();
  const ln = (u.lastName ?? '').trim();
  if (fn && ln) return `${fn} ${ln}`;
  if (fn) return fn;
  if (ln) return ln;
  return u.email?.split('@')[0] ?? 'Someone';
}

function pairLockKeys(a: string, b: string): [string, string] {
  return a < b ? [a, b] : [b, a];
}

@Injectable()
export class FriendsService {
  constructor(
    @InjectRepository(Friendship)
    private readonly friendshipRepository: Repository<Friendship>,
    @InjectRepository(User)
    private readonly userRepository: Repository<User>,
    private readonly notificationsService: NotificationsService,
    private readonly pushService: PushService,
    private readonly configService: ConfigService,
  ) {}

  private socialUser(user: User) {
    return serializeSocialUser(user, resolveJwtSecret(this.configService));
  }

  /** User IDs of accepted friends (for feed, messaging, etc.). */
  async listFriendUserIds(userId: string): Promise<string[]> {
    const friends = await this.listFriends(userId);
    return friends.map((u) => u.id);
  }

  async listFriends(userId: string): Promise<Omit<User, UserSocialPrivateFields>[]> {
    const rows = await this.friendshipRepository
      .createQueryBuilder('f')
      .leftJoinAndSelect('f.requester', 'r')
      .leftJoinAndSelect('f.addressee', 'a')
      .where('f.status = :status', { status: 'accepted' })
      .andWhere('(f.requesterId = :uid OR f.addresseeId = :uid)', { uid: userId })
      .getMany();

    return rows.map((f) =>
      this.socialUser(f.requesterId === userId ? f.addressee : f.requester),
    );
  }

  async sendRequest(
    userId: string,
    dto: SendFriendRequestDto,
  ): Promise<void> {
    const targetId = dto.userId;
    if (targetId === userId) {
      throw new BadRequestException('Cannot send a friend request to yourself');
    }

    const target = await this.userRepository.findOne({
      where: { id: targetId },
    });
    if (!target) {
      throw new NotFoundException('User not found');
    }

    const outcome = await this.friendshipRepository.manager.transaction(
      async (em): Promise<'pending' | 'merged_accept'> => {
        await this.lockPair(em, userId, targetId);

        const existing = await em.findOne(Friendship, {
          where: [
            { requesterId: userId, addresseeId: targetId },
            { requesterId: targetId, addresseeId: userId },
          ],
        });

        if (existing) {
          if (existing.status === 'accepted') {
            throw new BadRequestException('Already friends');
          }
          // Mutual race: they already requested us — accept that row instead of inserting reverse.
          if (
            existing.status === 'pending' &&
            existing.requesterId === targetId &&
            existing.addresseeId === userId
          ) {
            await em.update(
              Friendship,
              { id: existing.id, status: 'pending' },
              { status: 'accepted', updatedAt: new Date() },
            );
            return 'merged_accept';
          }
          throw new BadRequestException('Friend request already pending');
        }

        const row = em.create(Friendship, {
          requesterId: userId,
          addresseeId: targetId,
          status: 'pending',
        });
        await em.save(row);
        return 'pending';
      },
    );

    if (outcome === 'merged_accept') {
      await this.notifyAccepted(userId, targetId);
      return;
    }

    const requester = await this.userRepository.findOne({ where: { id: userId } });
    if (requester) {
      const name = userDisplayName(requester);
      const title = 'Friend request';
      const message = `${name} sent you a friend request`;
      await this.notificationsService.createForUser(targetId, {
        type: 'friend_request',
        title,
        message,
        icon: 'person.badge.plus',
        actionUrl: 'divehub://social',
      });
      await this.pushService.notifyUsers([targetId], title, message, {
        type: 'friend_request',
        actionUrl: 'divehub://social',
      });
    }
  }

  async listSent(userId: string) {
    const rows = await this.friendshipRepository.find({
      where: { requesterId: userId, status: 'pending' },
      relations: ['addressee'],
      order: { createdAt: 'DESC' },
    });
    return rows.map((f) => ({
      id: f.id,
      user: this.socialUser(f.addressee),
      createdAt: f.createdAt,
    }));
  }

  async listReceived(userId: string) {
    const rows = await this.friendshipRepository.find({
      where: { addresseeId: userId, status: 'pending' },
      relations: ['requester'],
      order: { createdAt: 'DESC' },
    });
    return rows.map((f) => ({
      id: f.id,
      user: this.socialUser(f.requester),
      createdAt: f.createdAt,
    }));
  }

  async accept(userId: string, requesterId: string): Promise<void> {
    const newlyAccepted = await this.friendshipRepository.manager.transaction(
      async (em): Promise<boolean> => {
        await this.lockPair(em, userId, requesterId);

        const row = await em.findOne(Friendship, {
          where: {
            requesterId,
            addresseeId: userId,
            status: 'pending',
          },
        });
        if (!row) {
          // Already friends via merge-on-send, or reverse accepted — treat as success if accepted exists.
          const accepted = await em.findOne(Friendship, {
            where: [
              { requesterId, addresseeId: userId, status: 'accepted' },
              {
                requesterId: userId,
                addresseeId: requesterId,
                status: 'accepted',
              },
            ],
          });
          if (accepted) {
            return false;
          }
          throw new NotFoundException('Friend request not found');
        }

        const upd = await em.update(
          Friendship,
          { id: row.id, addresseeId: userId, status: 'pending' },
          { status: 'accepted', updatedAt: new Date() },
        );
        if (!upd.affected) {
          throw new NotFoundException('Friend request not found');
        }

        // Drop any stray reverse pending (should be impossible after unordered unique).
        await em.delete(Friendship, {
          requesterId: userId,
          addresseeId: requesterId,
          status: 'pending',
        });
        return true;
      },
    );

    // Idempotent retries must not re-notify; only the first pending→accepted transition.
    if (newlyAccepted) {
      await this.notifyAccepted(userId, requesterId);
    }
  }

  async decline(userId: string, friendshipId: string): Promise<void> {
    const row = await this.friendshipRepository.findOne({
      where: { id: friendshipId },
    });
    // Addressee declines OR requester cancels — both remove a pending row.
    // (API summary: "Decline / cancel"; previously only addressee could act.)
    if (
      !row ||
      row.status !== 'pending' ||
      (row.addresseeId !== userId && row.requesterId !== userId)
    ) {
      throw new NotFoundException('Friend request not found');
    }
    await this.friendshipRepository.remove(row);
  }

  /** Remove an accepted friendship (either side). Idempotent if already gone. */
  async unfriend(userId: string, friendUserId: string): Promise<void> {
    if (friendUserId === userId) {
      throw new BadRequestException('Cannot unfriend yourself');
    }

    await this.friendshipRepository.manager.transaction(async (em) => {
      await this.lockPair(em, userId, friendUserId);

      const row = await em.findOne(Friendship, {
        where: [
          {
            requesterId: userId,
            addresseeId: friendUserId,
            status: 'accepted',
          },
          {
            requesterId: friendUserId,
            addresseeId: userId,
            status: 'accepted',
          },
        ],
      });
      if (!row) {
        throw new NotFoundException('Friendship not found');
      }
      await em.remove(row);
    });
  }

  private async lockPair(
    em: EntityManager,
    a: string,
    b: string,
  ): Promise<void> {
    const [low, high] = pairLockKeys(a, b);
    await em.query('SELECT pg_advisory_xact_lock(hashtext($1), hashtext($2))', [
      low,
      high,
    ]);
  }

  private async notifyAccepted(
    acceptorId: string,
    requesterId: string,
  ): Promise<void> {
    const acceptor = await this.userRepository.findOne({
      where: { id: acceptorId },
    });
    if (!acceptor) return;
    const name = userDisplayName(acceptor);
    const title = 'Friend request accepted';
    const message = `${name} accepted your friend request`;
    await this.notificationsService.createForUser(requesterId, {
      type: 'friend_request',
      title,
      message,
      icon: 'checkmark.circle',
      actionUrl: 'divehub://social',
    });
    await this.pushService.notifyUsers([requesterId], title, message, {
      type: 'friend_request',
      actionUrl: 'divehub://social',
    });
  }
}
