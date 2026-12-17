import {
  ConflictException,
  HttpException,
  HttpStatus,
  Injectable,
  Logger,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { In, Repository } from 'typeorm';
import * as fs from 'node:fs';
import * as http2 from 'node:http2';
import * as jwt from 'jsonwebtoken';
import { GoogleAuth } from 'google-auth-library';
import { UserPushDevice } from './entities/user-push-device.entity';
import { User } from '../users/entities/user.entity';
import { NotificationsService } from '../notifications/notifications.service';
import { diverProfileRecord } from '../common/diver-profile.util';
import { readNotificationSettings } from '../location/notification-settings-concurrency';

type FcmServiceAccount = {
  project_id?: string;
  client_email?: string;
  private_key?: string;
};

/** Tokens touched within this window need confirmReplace for cross-user reclaim. */
const PUSH_RECLAIM_RECENT_MS = 24 * 60 * 60 * 1000;
/** Max cross-user reclaims targeting the same victim user per rolling hour. */
const PUSH_RECLAIM_PER_VICTIM_PER_HOUR = 3;
/** Max cross-user reclaims initiated by the same actor per rolling hour. */
const PUSH_RECLAIM_PER_ACTOR_PER_HOUR = 10;
const PUSH_RECLAIM_WINDOW_MS = 60 * 60 * 1000;

type ReclaimOpts = {
  confirmReplace?: boolean;
};

/**
 * Sends chat/admin pushes via FCM (Android) and APNs (iOS) when credentials are configured.
 * Tokens are registered by clients at POST /api/users/me/push-token.
 */
@Injectable()
export class PushService {
  private readonly logger = new Logger(PushService.name);
  private fcmAuth: GoogleAuth | null = null;
  private fcmProjectId: string | null = null;
  private fcmInitAttempted = false;

  /** In-memory rolling windows (per-pod floor; multi-pod still fail-closed on confirm). */
  private readonly reclaimByVictim = new Map<string, number[]>();
  private readonly reclaimByActor = new Map<string, number[]>();

  constructor(
    @InjectRepository(UserPushDevice)
    private readonly deviceRepository: Repository<UserPushDevice>,
    @InjectRepository(User)
    private readonly userRepository: Repository<User>,
    private readonly notificationsService: NotificationsService,
  ) {}

  async registerToken(
    userId: string,
    token: string,
    platform: string,
    opts?: ReclaimOpts,
  ): Promise<void> {
    const t = token.trim();
    if (!t) {
      return;
    }
    const plat = (platform || 'ios').toLowerCase();
    const confirmReplace = opts?.confirmReplace === true;

    const existing = await this.deviceRepository.findOne({
      where: { token: t },
    });

    if (existing && existing.userId !== userId) {
      this.assertCrossUserReclaimAllowed(
        userId,
        existing,
        plat,
        confirmReplace,
      );
      // Explicit delete so Unique(token) handoff is atomic before upsert.
      await this.deviceRepository.delete({ id: existing.id });
      this.recordReclaim(userId, existing.userId);
    }

    await this.deviceRepository.upsert(
      {
        userId,
        token: t,
        platform: plat,
      },
      { conflictPaths: ['token'] },
    );
  }

  /**
   * Fail-closed cross-user reclaim: recently-active tokens (or platform
   * mismatch) require confirmReplace; rate-limit reclaims per victim + actor.
   */
  private assertCrossUserReclaimAllowed(
    actorUserId: string,
    existing: UserPushDevice,
    newPlatform: string,
    confirmReplace: boolean,
  ): void {
    this.assertReclaimRateLimits(actorUserId, existing.userId);

    const updatedAtMs = existing.updatedAt
      ? new Date(existing.updatedAt).getTime()
      : 0;
    const recentlyActive =
      Number.isFinite(updatedAtMs) &&
      Date.now() - updatedAtMs < PUSH_RECLAIM_RECENT_MS;
    const priorPlat = (existing.platform || '').toLowerCase();
    const platformMismatch =
      priorPlat.length > 0 &&
      newPlatform.length > 0 &&
      priorPlat !== newPlatform;

    if ((recentlyActive || platformMismatch) && !confirmReplace) {
      throw new ConflictException({
        message:
          'Push token is bound to another account; set confirmReplace to reclaim',
        code: 'push_token_in_use',
        recentlyActive,
        platformMismatch,
      });
    }
  }

  private assertReclaimRateLimits(
    actorUserId: string,
    victimUserId: string,
  ): void {
    const now = Date.now();
    const prune = (arr: number[]) =>
      arr.filter((t) => now - t < PUSH_RECLAIM_WINDOW_MS);

    const victimHits = prune(this.reclaimByVictim.get(victimUserId) ?? []);
    this.reclaimByVictim.set(victimUserId, victimHits);
    if (victimHits.length >= PUSH_RECLAIM_PER_VICTIM_PER_HOUR) {
      throw new HttpException(
        {
          message: 'Push token reclaim rate limit for this device binding',
          code: 'push_token_reclaim_rate_limited',
        },
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }

    const actorHits = prune(this.reclaimByActor.get(actorUserId) ?? []);
    this.reclaimByActor.set(actorUserId, actorHits);
    if (actorHits.length >= PUSH_RECLAIM_PER_ACTOR_PER_HOUR) {
      throw new HttpException(
        {
          message: 'Push token reclaim rate limit for this account',
          code: 'push_token_reclaim_rate_limited',
        },
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
  }

  private recordReclaim(actorUserId: string, victimUserId: string): void {
    const now = Date.now();
    const victimHits = this.reclaimByVictim.get(victimUserId) ?? [];
    victimHits.push(now);
    this.reclaimByVictim.set(victimUserId, victimHits);
    const actorHits = this.reclaimByActor.get(actorUserId) ?? [];
    actorHits.push(now);
    this.reclaimByActor.set(actorUserId, actorHits);
  }

  /** Drop all device tokens for a user (account wipe / all-device revoke). */
  async clearTokensForUser(userId: string): Promise<void> {
    const uid = String(userId ?? '').trim();
    if (!uid) return;
    await this.deviceRepository.delete({ userId: uid });
  }

  /** Drop only the given device token(s) for a user (single-device logout). */
  async clearTokensForUserDevices(
    userId: string,
    tokens: string[],
  ): Promise<void> {
    const uid = String(userId ?? '').trim();
    if (!uid) return;
    const unique = [
      ...new Set(
        tokens
          .map((t) => String(t ?? '').trim())
          .filter((t) => t.length > 0),
      ),
    ];
    if (!unique.length) return;
    await this.deviceRepository.delete({ userId: uid, token: In(unique) });
  }

  async notifyUsers(
    userIds: string[],
    title: string,
    body: string,
    data?: Record<string, string>,
  ): Promise<{
    audienceUserCount: number;
    allowedUserCount: number;
    deviceCount: number;
    deliveryAttemptCount: number;
    fcmSkippedNoCreds: boolean;
    apnsSkippedNoCreds: boolean;
  }> {
    const unique = [...new Set(userIds)].filter(Boolean);
    const empty = {
      audienceUserCount: unique.length,
      allowedUserCount: 0,
      deviceCount: 0,
      deliveryAttemptCount: 0,
      fcmSkippedNoCreds: false,
      apnsSkippedNoCreds: false,
    };
    if (!unique.length) {
      return empty;
    }
    const allowed = await this.filterByNotificationPrefs(unique, data);
    if (!allowed.length) {
      this.logger.debug(
        `Push: all ${unique.length} recipient(s) filtered by notification prefs ("${title}")`,
      );
      return { ...empty, allowedUserCount: 0 };
    }
    const devices = await this.deviceRepository.find({
      where: { userId: In(allowed) },
    });
    if (!devices.length) {
      this.logger.debug(
        `Push: no devices for ${allowed.length} user(s) ("${title}")`,
      );
      return {
        ...empty,
        allowedUserCount: allowed.length,
        deviceCount: 0,
      };
    }

    const android = devices.filter((d) =>
      ['android', 'fcm'].includes((d.platform || '').toLowerCase()),
    );
    const ios = devices.filter((d) =>
      ['ios', 'apns'].includes((d.platform || '').toLowerCase()),
    );

    // Absolute APNs badge ≈ unread inbox rows (client also reconciles chat unread on foreground).
    const iosBadgeByUser = new Map<string, number>();
    for (const uid of [...new Set(ios.map((d) => d.userId).filter(Boolean))]) {
      try {
        let n = await this.notificationsService.unreadCount(uid);
        // Message push often runs before createForUser — include this alert in the badge.
        if ((data?.type || '').toLowerCase() === 'message') {
          n += 1;
        }
        iosBadgeByUser.set(uid, n);
      } catch {
        iosBadgeByUser.set(uid, 1);
      }
    }

    const [fcm, apns] = await Promise.all([
      this.sendFcm(android.map((d) => d.token), title, body, data),
      this.sendApns(ios, title, body, data, iosBadgeByUser),
    ]);
    return {
      audienceUserCount: unique.length,
      allowedUserCount: allowed.length,
      deviceCount: devices.length,
      deliveryAttemptCount: fcm.attempted + apns.attempted,
      fcmSkippedNoCreds: fcm.skippedNoCreds,
      apnsSkippedNoCreds: apns.skippedNoCreds,
    };
  }

  /**
   * Honor diverProfile.notificationSettings before delivery.
   * - pushNotifications master off → drop
   * - data.type message → newMessages
   * - friend_request / friend_activity → friendActivity
   * - booking / booking_reminder → bookingReminders
   * - otherwise (admin, contributions, …) → master only
   */
  private async filterByNotificationPrefs(
    userIds: string[],
    data?: Record<string, string>,
  ): Promise<string[]> {
    const users = await this.userRepository.find({
      where: { id: In(userIds) },
      select: ['id', 'diverProfile'],
    });
    const byId = new Map(users.map((u) => [u.id, u]));
    const type = (data?.type || '').toLowerCase();

    return userIds.filter((id) => {
      const user = byId.get(id);
      if (!user) {
        // No row → allow (token may still exist for deleted race); rare.
        return true;
      }
      const prefs = readNotificationSettings(diverProfileRecord(user));
      if (!prefs.pushNotifications) {
        return false;
      }
      if (type === 'message') {
        return prefs.newMessages;
      }
      if (type === 'friend_request' || type === 'friend_activity') {
        return prefs.friendActivity;
      }
      if (type === 'booking' || type === 'booking_reminder') {
        return prefs.bookingReminders;
      }
      return true;
    });
  }

  private ensureFcm(): boolean {
    if (this.fcmInitAttempted) {
      return !!(this.fcmAuth && this.fcmProjectId);
    }
    this.fcmInitAttempted = true;
    const credPath =
      process.env.GOOGLE_APPLICATION_CREDENTIALS?.trim() ||
      process.env.FIREBASE_SERVICE_ACCOUNT_PATH?.trim() ||
      '';
    const jsonInline = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim() || '';
    try {
      let sa: FcmServiceAccount | null = null;
      if (jsonInline) {
        sa = JSON.parse(jsonInline) as FcmServiceAccount;
      } else if (credPath && fs.existsSync(credPath)) {
        sa = JSON.parse(fs.readFileSync(credPath, 'utf8')) as FcmServiceAccount;
      }
      const projectId =
        process.env.FIREBASE_PROJECT_ID?.trim() || sa?.project_id || '';
      if (!sa?.client_email || !sa?.private_key || !projectId) {
        this.logger.warn(
          'FCM not configured (set FIREBASE_SERVICE_ACCOUNT_PATH or GOOGLE_APPLICATION_CREDENTIALS + FIREBASE_PROJECT_ID)',
        );
        return false;
      }
      this.fcmProjectId = projectId;
      this.fcmAuth = new GoogleAuth({
        credentials: {
          client_email: sa.client_email,
          private_key: sa.private_key,
        },
        scopes: ['https://www.googleapis.com/auth/firebase.messaging'],
      });
      return true;
    } catch (e) {
      this.logger.warn(
        `FCM init failed: ${e instanceof Error ? e.message : String(e)}`,
      );
      return false;
    }
  }

  private async sendFcm(
    tokens: string[],
    title: string,
    body: string,
    data?: Record<string, string>,
  ): Promise<{ attempted: number; skippedNoCreds: boolean }> {
    if (!tokens.length) return { attempted: 0, skippedNoCreds: false };
    if (!this.ensureFcm() || !this.fcmAuth || !this.fcmProjectId) {
      this.logger.log(
        `Push FCM skipped (no credentials): "${title}" → ${tokens.length} token(s)`,
      );
      return { attempted: 0, skippedNoCreds: true };
    }
    const client = await this.fcmAuth.getClient();
    const url = `https://fcm.googleapis.com/v1/projects/${this.fcmProjectId}/messages:send`;
    let attempted = 0;
    for (const token of tokens) {
      try {
        await client.request({
          url,
          method: 'POST',
          data: {
            message: {
              token,
              notification: { title, body },
              data: data ?? {},
              android: {
                priority: 'HIGH',
                notification: { channel_id: 'divehub_messages', sound: 'default' },
              },
            },
          },
        });
        attempted += 1;
      } catch (e) {
        this.logger.warn(
          `FCM send failed: ${e instanceof Error ? e.message : String(e)}`,
        );
      }
    }
    return { attempted, skippedNoCreds: false };
  }

  private async sendApns(
    devices: UserPushDevice[],
    title: string,
    body: string,
    data?: Record<string, string>,
    badgeByUser?: Map<string, number>,
  ): Promise<{ attempted: number; skippedNoCreds: boolean }> {
    const tokens = devices.map((d) => d.token).filter(Boolean);
    if (!tokens.length) return { attempted: 0, skippedNoCreds: false };
    const keyPath = process.env.APNS_KEY_PATH?.trim() || '';
    const keyId = process.env.APNS_KEY_ID?.trim() || '';
    const teamId = process.env.APNS_TEAM_ID?.trim() || '';
    const bundleId =
      process.env.APNS_BUNDLE_ID?.trim() || 'Dive-Hub.ru';
    const useSandbox =
      (process.env.APNS_USE_SANDBOX || '').toLowerCase() === 'true' ||
      (process.env.APNS_USE_SANDBOX || '') === '1';
    if (!keyPath || !keyId || !teamId || !fs.existsSync(keyPath)) {
      this.logger.log(
        `Push APNs skipped (no credentials): "${title}" → ${tokens.length} token(s)`,
      );
      return { attempted: 0, skippedNoCreds: true };
    }
    let key: string;
    try {
      key = fs.readFileSync(keyPath, 'utf8');
    } catch (e) {
      this.logger.warn(
        `APNs key read failed: ${e instanceof Error ? e.message : String(e)}`,
      );
      return { attempted: 0, skippedNoCreds: true };
    }
    const host = useSandbox
      ? 'api.sandbox.push.apple.com'
      : 'api.push.apple.com';
    const providerToken = jwt.sign({}, key, {
      algorithm: 'ES256',
      keyid: keyId,
      issuer: teamId,
      expiresIn: '50m',
    });

    let attempted = 0;
    for (const device of devices) {
      const deviceToken = device.token;
      if (!deviceToken) continue;
      const badge = badgeByUser?.get(device.userId);
      const ok = await new Promise<boolean>((resolve) => {
        const client = http2.connect(`https://${host}`);
        client.on('error', (err) => {
          this.logger.warn(`APNs connect error: ${err.message}`);
          client.close();
          resolve(false);
        });
        const payload = JSON.stringify({
          aps: {
            alert: { title, body },
            sound: 'default',
            ...(typeof badge === 'number' ? { badge: Math.max(0, badge) } : {}),
          },
          ...(data ?? {}),
        });
        const req = client.request({
          ':method': 'POST',
          ':path': `/3/device/${deviceToken}`,
          authorization: `bearer ${providerToken}`,
          'apns-topic': bundleId,
          'apns-push-type': 'alert',
          'apns-priority': '10',
          'content-type': 'application/json',
        });
        req.setEncoding('utf8');
        let status = 0;
        let respBody = '';
        req.on('response', (headers) => {
          status = Number(headers[':status'] || 0);
        });
        req.on('data', (chunk) => {
          respBody += chunk;
        });
        req.on('end', () => {
          if (status < 200 || status >= 300) {
            this.logger.warn(`APNs send status=${status} body=${respBody}`);
            client.close();
            resolve(false);
            return;
          }
          client.close();
          resolve(true);
        });
        req.on('error', (err) => {
          this.logger.warn(`APNs request error: ${err.message}`);
          client.close();
          resolve(false);
        });
        req.end(payload);
      });
      if (ok) attempted += 1;
    }
    return { attempted, skippedNoCreds: false };
  }
}
