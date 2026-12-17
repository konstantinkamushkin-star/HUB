import {
  BadRequestException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { UserLocationEntity } from './entities/user-location.entity';
import { FriendsService } from '../friends/friends.service';
import {
  blurCoordinates,
  bucketDistanceKm,
  haversineKm,
} from '../common/geo.util';
import {
  diverProfileRecord,
  isDiscoverableUser,
  privacyAllows,
} from '../common/diver-profile.util';
import { UserAccountStatus } from '../common/statuses';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { withFreshPrivateMediaSignature } from '../media/media-signed-url.util';
import { MediaService } from '../media/media.service';
import { RuAccountService } from '../ru-accounts/ru-account.service';
import { ReportLocationDto } from './dto/report-location.dto';
import { UpdateLocationSettingsDto } from './dto/update-location-settings.dto';
import { UpdatePrivacySettingsDto } from './dto/update-privacy-settings.dto';
import { UpdateNotificationSettingsDto } from './dto/update-notification-settings.dto';
import {
  assertPrivacySettingsConcurrency,
  readPrivacySettingsRev,
} from './privacy-settings-concurrency';
import {
  assertNotificationSettingsConcurrency,
  readNotificationSettings,
  readNotificationSettingsRev,
  type NotificationSettingsPayload,
} from './notification-settings-concurrency';

export type FriendLocationDto = {
  userId: string;
  firstName: string | null;
  lastName: string | null;
  avatarUrl: string | null;
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
  source: string;
  updatedAt: string;
  distanceKm?: number;
};

export type DiscoverUserDto = {
  userId: string;
  firstName: string | null;
  lastName: string | null;
  avatarUrl: string | null;
  latitude: number;
  longitude: number;
  distanceKm: number;
  updatedAt: string;
};

/** Allowlisted boolean keys for diverProfile.privacy (field visibility). */
const PROFILE_PRIVACY_BOOL_KEYS = new Set([
  'showProfilePhoto',
  'showCertificationLevel',
  'showNumberOfDives',
  'showLocation',
  'showLastDive',
  'showEquipment',
  'showBuddySearchStatus',
  'showLogbook',
  'showContactOptions',
]);

function sanitizeProfilePrivacyPatch(
  raw: Record<string, unknown>,
): Record<string, boolean> {
  const out: Record<string, boolean> = {};
  for (const key of Object.keys(raw)) {
    if (!PROFILE_PRIVACY_BOOL_KEYS.has(key)) {
      continue;
    }
    const v = raw[key];
    if (typeof v === 'boolean') {
      out[key] = v;
    } else if (v === 0 || v === 1) {
      out[key] = v === 1;
    }
  }
  return out;
}

@Injectable()
export class LocationService {
  constructor(
    @InjectRepository(UserLocationEntity)
    private readonly locationRepo: Repository<UserLocationEntity>,
    @InjectRepository(User)
    private readonly userRepo: Repository<User>,
    private readonly friendsService: FriendsService,
    private readonly configService: ConfigService,
    private readonly mediaService: MediaService,
    private readonly ruAccounts: RuAccountService,
  ) {}

  private signAvatar(url: string | null): string | null {
    // Strip uid — avatars stay HMAC-only for Coil (parity with signAvatarUrlField).
    return withFreshPrivateMediaSignature(
      url,
      resolveJwtSecret(this.configService),
      { ownerUserId: null },
    );
  }

  /** Honor showProfilePhoto (parity with GET /users/:id + social cards). */
  private avatarForViewer(user: User): string | null {
    if (!privacyAllows(user, 'showProfilePhoto', true)) {
      return null;
    }
    return this.signAvatar(user.avatarUrl ?? null);
  }

  /** On-read: move legacy public avatar files into private user-media. */
  private async migrateAvatarIfNeeded(user: User): Promise<User> {
    const raw = user.avatarUrl?.trim();
    if (!raw || raw.startsWith('preset:')) return user;
    const next = await this.mediaService.ensurePrivateUserMediaUrl(raw);
    if (!next || next === raw) return user;
    user.avatarUrl = next;
    await this.ruAccounts.patchAvatar(user.id, next);
    await this.userRepo.update(user.id, {
      avatarUrl: this.ruAccounts.nlAvatarColumnValue(user, next),
    });
    return user;
  }

  /** GDPR / account delete — drop last-known coordinates for the user. */
  async clearLocationForUser(userId: string): Promise<void> {
    await this.locationRepo.delete({ userId });
  }

  async updatePrivacySettings(
    userId: string,
    dto: UpdatePrivacySettingsDto,
  ): Promise<{ ok: true; privacySettingsRev: number }> {
    const touchesPrivacy =
      dto.shareLocation !== undefined ||
      dto.publicProfile !== undefined ||
      dto.showInFriendSearch !== undefined ||
      dto.shareLogbook !== undefined ||
      dto.profilePrivacy !== undefined;
    if (!touchesPrivacy) {
      throw new BadRequestException('No privacy settings to update');
    }

    return this.userRepo.manager.transaction(async (em) => {
      const user = await em.findOne(User, {
        where: { id: userId },
        lock: { mode: 'pessimistic_write' },
      });
      if (!user) {
        throw new NotFoundException('User not found');
      }
      const currentRev = readPrivacySettingsRev(user);
      user.privacySettingsRev = assertPrivacySettingsConcurrency(
        currentRev,
        dto.expectedPrivacySettingsRev,
      );

      if (dto.shareLocation !== undefined) {
        user.shareLocation = dto.shareLocation;
        if (!dto.shareLocation) {
          await em.delete(UserLocationEntity, { userId });
          const prev = diverProfileRecord(user) ?? {};
          user.diverProfile = { ...prev, lookingForBuddy: false };
        }
        // Enabling shareLocation must not auto-force lookingForBuddy / discoverableNearby.
      }
      if (dto.publicProfile !== undefined) {
        user.publicProfile = dto.publicProfile;
      }
      if (dto.showInFriendSearch !== undefined) {
        user.showInFriendSearch = dto.showInFriendSearch;
      }
      if (dto.shareLogbook !== undefined) {
        user.shareLogbook = dto.shareLogbook;
      }
      if (dto.profilePrivacy !== undefined) {
        const prev = diverProfileRecord(user) ?? {};
        const existingRaw = prev['privacy'];
        const existing =
          existingRaw !== null &&
          typeof existingRaw === 'object' &&
          !Array.isArray(existingRaw)
            ? { ...(existingRaw as Record<string, unknown>) }
            : {};
        const patch = sanitizeProfilePrivacyPatch(dto.profilePrivacy);
        user.diverProfile = {
          ...prev,
          privacy: { ...existing, ...patch },
        };
      }
      await em.save(user);
      return { ok: true as const, privacySettingsRev: user.privacySettingsRev };
    });
  }

  async updateNotificationSettings(
    userId: string,
    dto: UpdateNotificationSettingsDto,
  ): Promise<{
    ok: true;
    notificationSettings: NotificationSettingsPayload;
    notificationSettingsRev: number;
  }> {
    const touches =
      dto.pushNotifications !== undefined ||
      dto.bookingReminders !== undefined ||
      dto.friendActivity !== undefined ||
      dto.newMessages !== undefined;
    if (!touches) {
      throw new BadRequestException('No notification settings to update');
    }

    return this.userRepo.manager.transaction(async (em) => {
      const user = await em.findOne(User, {
        where: { id: userId },
        lock: { mode: 'pessimistic_write' },
      });
      if (!user) {
        throw new NotFoundException('User not found');
      }
      const prev = diverProfileRecord(user) ?? {};
      const currentRev = readNotificationSettingsRev(prev);
      const nextRev = assertNotificationSettingsConcurrency(
        currentRev,
        dto.expectedNotificationSettingsRev,
      );
      const current = readNotificationSettings(prev);
      const next: NotificationSettingsPayload = {
        pushNotifications:
          dto.pushNotifications !== undefined
            ? dto.pushNotifications
            : current.pushNotifications,
        bookingReminders:
          dto.bookingReminders !== undefined
            ? dto.bookingReminders
            : current.bookingReminders,
        friendActivity:
          dto.friendActivity !== undefined
            ? dto.friendActivity
            : current.friendActivity,
        newMessages:
          dto.newMessages !== undefined
            ? dto.newMessages
            : current.newMessages,
      };
      user.diverProfile = {
        ...prev,
        notificationSettings: next,
        notificationSettingsRev: nextRev,
        notificationSettingsUpdatedAt: new Date().toISOString(),
      };
      await em.save(user);
      return {
        ok: true as const,
        notificationSettings: next,
        notificationSettingsRev: nextRev,
      };
    });
  }

  async updateLocationSettings(
    userId: string,
    dto: UpdateLocationSettingsDto,
  ): Promise<{
    ok: true;
    shareLocation: boolean;
    discoverableNearby: boolean;
    privacySettingsRev?: number;
  }> {
    const touchesShare = dto.shareLocation !== undefined;
    const touchesDiscover = dto.discoverableNearby !== undefined;
    if (!touchesShare && !touchesDiscover) {
      throw new BadRequestException('No location settings to update');
    }

    return this.userRepo.manager.transaction(async (em) => {
      const user = await em.findOne(User, {
        where: { id: userId },
        lock: { mode: 'pessimistic_write' },
      });
      if (!user) {
        throw new NotFoundException('User not found');
      }

      // shareLocation is a privacy column — never write it without privacySettingsRev.
      if (touchesShare) {
        const currentRev = readPrivacySettingsRev(user);
        user.privacySettingsRev = assertPrivacySettingsConcurrency(
          currentRev,
          dto.expectedPrivacySettingsRev,
        );
        user.shareLocation = dto.shareLocation!;
        if (!dto.shareLocation) {
          await em.delete(UserLocationEntity, { userId });
          const prev = diverProfileRecord(user) ?? {};
          user.diverProfile = { ...prev, lookingForBuddy: false };
        }
        // Enabling shareLocation must not auto-force lookingForBuddy / discoverableNearby.
      }

      if (touchesDiscover && dto.shareLocation !== false) {
        const prev = diverProfileRecord(user) ?? {};
        user.diverProfile = {
          ...prev,
          lookingForBuddy: dto.discoverableNearby,
        };
      }

      await em.save(user);
      const dp = diverProfileRecord(user);
      return {
        ok: true as const,
        shareLocation: user.shareLocation,
        discoverableNearby: dp?.lookingForBuddy === true,
        ...(touchesShare
          ? { privacySettingsRev: user.privacySettingsRev }
          : {}),
      };
    });
  }

  async reportLocation(
    userId: string,
    dto: ReportLocationDto,
  ): Promise<{ ok: true; updatedAt: string }> {
    const user = await this.userRepo.findOne({ where: { id: userId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }
    // Do not auto-enable shareLocation here — that raced privacySettingsRev.
    // Clients must PATCH /users/me/settings/privacy first; dto.shareLocation is ignored.
    if (!user.shareLocation) {
      throw new BadRequestException('Location sharing is disabled');
    }

    const source = dto.source ?? 'last_known';
    let row = await this.locationRepo.findOne({ where: { userId } });

    // Skip only when the point is effectively unchanged (clients already
    // debounce). Never return "ok" while leaving stale coordinates in DB.
    if (row) {
      const movedKm = haversineKm(
        row.latitude,
        row.longitude,
        dto.latitude,
        dto.longitude,
      );
      const ageMs = Date.now() - row.updatedAt.getTime();
      if (movedKm < 0.04 && ageMs < 15_000 && row.source === source) {
        return { ok: true, updatedAt: row.updatedAt.toISOString() };
      }
      row.latitude = dto.latitude;
      row.longitude = dto.longitude;
      row.accuracyMeters = dto.accuracyMeters ?? null;
      row.source = source;
      row.updatedAt = new Date();
    } else {
      row = this.locationRepo.create({
        userId,
        latitude: dto.latitude,
        longitude: dto.longitude,
        accuracyMeters: dto.accuracyMeters ?? null,
        source,
      });
    }
    const saved = await this.locationRepo.save(row);
    return { ok: true, updatedAt: saved.updatedAt.toISOString() };
  }

  async listFriendLocations(
    userId: string,
    viewerLat?: number,
    viewerLng?: number,
  ): Promise<FriendLocationDto[]> {
    const friends = await this.friendsService.listFriends(userId);
    const shareIds = friends
      .filter((f) => f.shareLocation === true)
      .map((f) => f.id);
    if (!shareIds.length) {
      return [];
    }

    const rows = await this.locationRepo
      .createQueryBuilder('loc')
      .innerJoinAndSelect('loc.user', 'u')
      .where('loc.userId IN (:...ids)', { ids: shareIds })
      .getMany();

    const out: FriendLocationDto[] = [];
    for (const loc of rows) {
      const u = await this.migrateAvatarIfNeeded(loc.user!);
      const item: FriendLocationDto = {
        userId: loc.userId,
        firstName: u.firstName ?? null,
        lastName: u.lastName ?? null,
        avatarUrl: this.avatarForViewer(u),
        latitude: loc.latitude,
        longitude: loc.longitude,
        accuracyMeters: loc.accuracyMeters,
        source: loc.source,
        updatedAt: loc.updatedAt.toISOString(),
      };
      if (
        viewerLat !== undefined &&
        viewerLng !== undefined &&
        !Number.isNaN(viewerLat) &&
        !Number.isNaN(viewerLng)
      ) {
        item.distanceKm = haversineKm(
          viewerLat,
          viewerLng,
          loc.latitude,
          loc.longitude,
        );
      }
      out.push(item);
    }
    return out;
  }

  async discoverNearby(
    userId: string,
    lat: number,
    lng: number,
    radiusKm = 100,
    fromLat?: number,
    fromLng?: number,
  ): Promise<DiscoverUserDto[]> {
    if (Number.isNaN(lat) || Number.isNaN(lng)) {
      throw new BadRequestException('lat and lng are required');
    }
    // Half Earth circumference — clients may pass map-viewport radius for world browse.
    const cap = Math.min(Math.max(radiusKm, 1), 20_015);

    // Search around map/query center; report distance from the viewer's GPS when provided.
    const distLat =
      fromLat !== undefined && !Number.isNaN(fromLat) ? fromLat : lat;
    const distLng =
      fromLng !== undefined && !Number.isNaN(fromLng) ? fromLng : lng;

    const friendIds = new Set(await this.friendsService.listFriendUserIds(userId));

    const locations = await this.locationRepo
      .createQueryBuilder('loc')
      .innerJoinAndSelect('loc.user', 'u')
      .where('loc.userId != :me', { me: userId })
      .andWhere('u.accountStatus = :active', {
        active: UserAccountStatus.ACTIVE,
      })
      .andWhere('u.share_location = true')
      .andWhere('u.show_in_friend_search = true')
      // discoverableNearby / lookingForBuddy must be explicitly true (opt-out respected).
      .andWhere(`(u.diver_profile->>'lookingForBuddy') = 'true'`)
      .getMany();

    const out: DiscoverUserDto[] = [];
    for (const loc of locations) {
      let u = loc.user!;
      if (friendIds.has(u.id)) {
        continue;
      }
      if (!isDiscoverableUser(u)) {
        continue;
      }
      const inViewport = haversineKm(lat, lng, loc.latitude, loc.longitude);
      if (inViewport > cap) {
        continue;
      }
      u = await this.migrateAvatarIfNeeded(u);
      // Deterministic blur + distance-from-blurred: Math.random offsets were
      // averageable across retries, and exact haversine + arbitrary fromLat/lng
      // enabled multilateration of the true point.
      const blurred = blurCoordinates(loc.latitude, loc.longitude, {
        subjectId: u.id,
        pepper: resolveJwtSecret(this.configService),
      });
      const dist = haversineKm(
        distLat,
        distLng,
        blurred.latitude,
        blurred.longitude,
      );
      out.push({
        userId: u.id,
        firstName: u.firstName ?? null,
        lastName: u.lastName ?? null,
        avatarUrl: this.avatarForViewer(u),
        latitude: blurred.latitude,
        longitude: blurred.longitude,
        distanceKm: bucketDistanceKm(dist, 0.5),
        updatedAt: loc.updatedAt.toISOString(),
      });
    }

    out.sort((a, b) => a.distanceKm - b.distanceKm);
    return out.slice(0, 100);
  }
}
