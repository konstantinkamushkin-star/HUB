import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { randomUUID } from 'crypto';
import { In, Repository } from 'typeorm';
import { GroupTripEntity } from './entities/group-trip.entity';
import { GroupTripMemberEntity } from './entities/group-trip-member.entity';
import { CreateGroupTripDto } from './dto/create-group-trip.dto';
import { ChatService } from '../chat/chat.service';
import { FriendsService } from '../friends/friends.service';
import { User } from '../users/entities/user.entity';
import { NotificationsService } from '../notifications/notifications.service';
import { PushService } from '../push/push.service';

export type GroupTripItineraryItem = {
  id: string;
  date: string;
  time: string;
  activity: string;
  diveSiteId: string | null;
  diveCenterId: string | null;
  notes: string | null;
};

export type GroupTripResponse = {
  id: string;
  name: string;
  description: string | null;
  destination: string | null;
  organizerId: string;
  chatId: string;
  /** Accepted members only (chat participants). */
  participants: string[];
  /** Friend invites awaiting accept — not in chat until accepted. */
  pendingInvites: string[];
  /** Caller's membership status on this trip. */
  myStatus: 'accepted' | 'pending';
  itinerary: GroupTripItineraryItem[];
  startDate: string | null;
  endDate: string | null;
  createdAt: string;
  updatedAt: string;
};

function userDisplayName(u: User): string {
  const fn = (u.firstName ?? '').trim();
  const ln = (u.lastName ?? '').trim();
  if (fn && ln) return `${fn} ${ln}`;
  if (fn) return fn;
  if (ln) return ln;
  return u.email?.split('@')[0] ?? 'Someone';
}

@Injectable()
export class GroupTripsService {
  constructor(
    @InjectRepository(GroupTripEntity)
    private readonly tripRepo: Repository<GroupTripEntity>,
    @InjectRepository(GroupTripMemberEntity)
    private readonly memberRepo: Repository<GroupTripMemberEntity>,
    @InjectRepository(User)
    private readonly userRepo: Repository<User>,
    private readonly chatService: ChatService,
    private readonly friendsService: FriendsService,
    private readonly notificationsService: NotificationsService,
    private readonly pushService: PushService,
  ) {}

  private async toResponse(
    trip: GroupTripEntity,
    viewerId: string,
  ): Promise<GroupTripResponse> {
    const members = await this.memberRepo.find({ where: { tripId: trip.id } });
    const accepted = members.filter(
      (m) => String(m.status || 'accepted').toLowerCase() !== 'pending',
    );
    const pending = members.filter(
      (m) => String(m.status || '').toLowerCase() === 'pending',
    );
    const mine = members.find((m) => m.userId === viewerId);
    const myStatus: 'accepted' | 'pending' =
      mine && String(mine.status || '').toLowerCase() === 'pending'
        ? 'pending'
        : 'accepted';
    return {
      id: trip.id,
      name: trip.name,
      description: trip.description,
      destination: trip.destination,
      organizerId: trip.organizerId,
      chatId: trip.chatConversationId!,
      participants: accepted.map((m) => m.userId),
      pendingInvites: pending.map((m) => m.userId),
      myStatus,
      itinerary: this.normalizeItinerary(trip.itinerary),
      startDate: trip.startDate,
      endDate: trip.endDate,
      createdAt: trip.createdAt.toISOString(),
      updatedAt: trip.updatedAt.toISOString(),
    };
  }

  private normalizeItinerary(raw: unknown): GroupTripItineraryItem[] {
    if (!Array.isArray(raw)) return [];
    const out: GroupTripItineraryItem[] = [];
    for (const item of raw) {
      if (!item || typeof item !== 'object') continue;
      const o = item as Record<string, unknown>;
      const id = o.id != null ? String(o.id) : '';
      const date = o.date != null ? String(o.date) : '';
      const time = o.time != null ? String(o.time) : '09:00';
      const activity = o.activity != null ? String(o.activity) : '';
      if (!id || !date || !activity) continue;
      out.push({
        id,
        date,
        time,
        activity,
        diveSiteId: o.diveSiteId != null ? String(o.diveSiteId) : null,
        diveCenterId: o.diveCenterId != null ? String(o.diveCenterId) : null,
        notes: o.notes != null ? String(o.notes) : null,
      });
    }
    return out;
  }

  /** Any membership row (pending or accepted) — for viewing invite details. */
  private async assertAnyMembership(
    tripId: string,
    userId: string,
  ): Promise<{ trip: GroupTripEntity; member: GroupTripMemberEntity }> {
    const trip = await this.tripRepo.findOne({ where: { id: tripId } });
    if (!trip) {
      throw new NotFoundException('Group trip not found');
    }
    const member = await this.memberRepo.findOne({
      where: { tripId, userId },
    });
    if (!member) {
      throw new ForbiddenException('Not a member of this trip');
    }
    return { trip, member };
  }

  /** Accepted membership only — chat, itinerary edits, organizer actions. */
  private async assertAcceptedMember(
    tripId: string,
    userId: string,
  ): Promise<GroupTripEntity> {
    const { trip, member } = await this.assertAnyMembership(tripId, userId);
    if (String(member.status || '').toLowerCase() === 'pending') {
      throw new ForbiddenException(
        'Accept the trip invite before using trip features',
      );
    }
    return trip;
  }

  private async notifyInvite(
    inviteeId: string,
    organizerId: string,
    trip: GroupTripEntity,
  ): Promise<void> {
    const organizer = await this.userRepo.findOne({ where: { id: organizerId } });
    const name = organizer ? userDisplayName(organizer) : 'A friend';
    const title = 'Group trip invite';
    const message = `${name} invited you to “${trip.name}”`;
    const actionUrl = `divehub://social?groupTripId=${trip.id}`;
    await this.notificationsService.createForUser(inviteeId, {
      type: 'group_trip_invite',
      title,
      message,
      icon: 'person.3',
      actionUrl,
    });
    await this.pushService.notifyUsers([inviteeId], title, message, {
      type: 'group_trip_invite',
      actionUrl,
      groupTripId: trip.id,
    });
  }

  async listForUser(userId: string): Promise<GroupTripResponse[]> {
    const memberships = await this.memberRepo.find({ where: { userId } });
    if (!memberships.length) {
      return [];
    }
    const tripIds = memberships.map((m) => m.tripId);
    const trips = await this.tripRepo.find({
      where: { id: In(tripIds) },
      order: { startDate: 'DESC', updatedAt: 'DESC' },
    });
    const out: GroupTripResponse[] = [];
    for (const t of trips) {
      out.push(await this.toResponse(t, userId));
    }
    return out;
  }

  async getById(tripId: string, userId: string): Promise<GroupTripResponse> {
    await this.assertAnyMembership(tripId, userId);
    const trip = await this.tripRepo.findOneOrFail({ where: { id: tripId } });
    return this.toResponse(trip, userId);
  }

  async create(
    organizerId: string,
    dto: CreateGroupTripDto,
  ): Promise<GroupTripResponse> {
    const inviteIds = [...new Set(dto.memberUserIds ?? [])].filter(
      (id) => id !== organizerId,
    );

    const friends = await this.friendsService.listFriendUserIds(organizerId);
    for (const mid of inviteIds) {
      if (!friends.includes(mid)) {
        throw new BadRequestException(
          `User ${mid} is not in your friends list`,
        );
      }
    }

    const trip = this.tripRepo.create({
      name: dto.name.trim(),
      description: dto.description?.trim() || null,
      destination: dto.destination?.trim() || null,
      organizerId,
      startDate: dto.startDate ?? null,
      endDate: dto.endDate ?? null,
      chatConversationId: null,
      itinerary: [],
    });
    const savedTrip = await this.tripRepo.save(trip);

    // Consent: only organizer joins chat. Friends get pending invites — never
    // force-added to chat or accepted membership.
    const chatId = await this.chatService.createTripGroupChat(
      savedTrip.id,
      savedTrip.name,
      [organizerId],
    );
    savedTrip.chatConversationId = chatId;
    await this.tripRepo.save(savedTrip);

    const memberRows: Partial<GroupTripMemberEntity>[] = [
      {
        tripId: savedTrip.id,
        userId: organizerId,
        role: 'organizer',
        status: 'accepted',
      },
      ...inviteIds.map((uid) => ({
        tripId: savedTrip.id,
        userId: uid,
        role: 'member',
        status: 'pending',
      })),
    ];
    await this.memberRepo.save(
      memberRows.map((r) => this.memberRepo.create(r)),
    );

    for (const uid of inviteIds) {
      await this.notifyInvite(uid, organizerId, savedTrip);
    }

    return this.toResponse(savedTrip, organizerId);
  }

  /**
   * Organizer invites a friend — creates a pending membership only.
   * Invitee must accept before joining chat / becoming a participant.
   */
  async addMember(
    tripId: string,
    actorId: string,
    newUserId: string,
  ): Promise<GroupTripResponse> {
    const trip = await this.assertAcceptedMember(tripId, actorId);
    if (trip.organizerId !== actorId) {
      throw new ForbiddenException('Only the organizer can invite members');
    }
    if (newUserId === actorId) {
      throw new BadRequestException('Already a member');
    }

    const friends = await this.friendsService.listFriendUserIds(actorId);
    if (!friends.includes(newUserId)) {
      throw new BadRequestException('Can only invite friends');
    }

    const existing = await this.memberRepo.findOne({
      where: { tripId, userId: newUserId },
    });
    if (existing) {
      if (String(existing.status || '').toLowerCase() === 'pending') {
        return this.toResponse(trip, actorId);
      }
      return this.toResponse(trip, actorId);
    }

    await this.memberRepo.save(
      this.memberRepo.create({
        tripId,
        userId: newUserId,
        role: 'member',
        status: 'pending',
      }),
    );

    await this.notifyInvite(newUserId, actorId, trip);

    const fresh = await this.tripRepo.findOneOrFail({ where: { id: tripId } });
    return this.toResponse(fresh, actorId);
  }

  /** Invitee accepts — becomes accepted member and joins trip chat. */
  async acceptInvite(
    tripId: string,
    userId: string,
  ): Promise<GroupTripResponse> {
    const { trip, member } = await this.assertAnyMembership(tripId, userId);
    if (member.role === 'organizer') {
      return this.toResponse(trip, userId);
    }
    if (String(member.status || '').toLowerCase() !== 'pending') {
      return this.toResponse(trip, userId);
    }

    member.status = 'accepted';
    member.joinedAt = new Date();
    await this.memberRepo.save(member);

    if (trip.chatConversationId) {
      await this.chatService.addUserToTripGroupChat(
        trip.chatConversationId,
        userId,
      );
    }

    const fresh = await this.tripRepo.findOneOrFail({ where: { id: tripId } });
    return this.toResponse(fresh, userId);
  }

  /** Invitee declines — removes pending membership (no chat ever added). */
  async declineInvite(
    tripId: string,
    userId: string,
  ): Promise<{ ok: true }> {
    const { member } = await this.assertAnyMembership(tripId, userId);
    if (member.role === 'organizer') {
      throw new BadRequestException('Organizer cannot decline their own trip');
    }
    if (String(member.status || '').toLowerCase() !== 'pending') {
      throw new BadRequestException('No pending invite to decline');
    }
    await this.memberRepo.delete({ tripId, userId });
    return { ok: true };
  }

  /**
   * Accepted member leaves the trip (and trip chat). Organizer cannot leave —
   * they must remove others or keep ownership.
   */
  async leave(
    tripId: string,
    userId: string,
  ): Promise<{ ok: true }> {
    const { trip, member } = await this.assertAnyMembership(tripId, userId);
    if (member.role === 'organizer' || trip.organizerId === userId) {
      throw new BadRequestException(
        'Organizer cannot leave; transfer ownership or cancel the trip',
      );
    }
    await this.memberRepo.delete({ tripId, userId });
    if (
      trip.chatConversationId &&
      String(member.status || '').toLowerCase() !== 'pending'
    ) {
      await this.chatService.removeUserFromTripGroupChat(
        trip.chatConversationId,
        userId,
      );
    }
    return { ok: true };
  }

  /**
   * Organizer removes a member (accepted or pending invite) and drops them
   * from trip chat when they had been accepted.
   */
  async removeMember(
    tripId: string,
    actorId: string,
    targetUserId: string,
  ): Promise<GroupTripResponse> {
    const trip = await this.assertAcceptedMember(tripId, actorId);
    if (trip.organizerId !== actorId) {
      throw new ForbiddenException('Only the organizer can remove members');
    }
    if (targetUserId === actorId) {
      throw new BadRequestException('Organizer cannot remove themselves');
    }
    const target = await this.memberRepo.findOne({
      where: { tripId, userId: targetUserId },
    });
    if (!target) {
      throw new NotFoundException('Member not found on this trip');
    }
    if (target.role === 'organizer') {
      throw new BadRequestException('Cannot remove the organizer');
    }
    const wasAccepted =
      String(target.status || '').toLowerCase() !== 'pending';
    await this.memberRepo.delete({ tripId, userId: targetUserId });
    if (wasAccepted && trip.chatConversationId) {
      await this.chatService.removeUserFromTripGroupChat(
        trip.chatConversationId,
        targetUserId,
      );
    }
    const fresh = await this.tripRepo.findOneOrFail({ where: { id: tripId } });
    return this.toResponse(fresh, actorId);
  }

  async addItineraryItem(
    tripId: string,
    userId: string,
    dto: {
      id?: string;
      date: string;
      time: string;
      activity: string;
      diveSiteId?: string | null;
      diveCenterId?: string | null;
      notes?: string | null;
    },
  ): Promise<GroupTripResponse> {
    const trip = await this.assertAcceptedMember(tripId, userId);
    const item: GroupTripItineraryItem = {
      id: (dto.id && String(dto.id).trim()) || randomUUID(),
      date: String(dto.date).slice(0, 10),
      time: String(dto.time).trim() || '09:00',
      activity: String(dto.activity).trim(),
      diveSiteId: dto.diveSiteId?.trim() || null,
      diveCenterId: dto.diveCenterId?.trim() || null,
      notes: dto.notes?.trim() || null,
    };
    if (!item.activity) {
      throw new BadRequestException('activity is required');
    }
    const current = this.normalizeItinerary(trip.itinerary);
    trip.itinerary = [...current, item];
    await this.tripRepo.save(trip);
    return this.toResponse(trip, userId);
  }
}
