import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { UsersService } from '../users/users.service';
import { AuthService, serializePublicUser } from '../auth/auth.service';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import {
  AdminRole,
  canMutateTargetUserRole,
  canViewSensitiveUserPii,
  isAdminRole,
} from '../auth/rbac/admin-roles';
import { withSignedAvatar } from '../media/sign-avatar-url';
import { UpdateUserStatusDto } from './dto/update-user-status.dto';
import { UpdateUserRoleDto } from './dto/update-user-role.dto';
import { UpdateUserSubscriptionDto } from './dto/update-user-subscription.dto';
import { AuditLogService } from './audit-log.service';
import { UserAccountStatus } from '../common/statuses';
import { BuddySearchService } from '../buddy-search/buddy-search.service';

const SESSION_KILL_STATUSES = new Set<string>([
  UserAccountStatus.SUSPENDED,
  UserAccountStatus.BANNED,
  UserAccountStatus.DELETED,
  UserAccountStatus.MERGED,
]);

@Injectable()
export class AdminUsersService {
  constructor(
    @InjectRepository(User)
    private readonly usersRepo: Repository<User>,
    private readonly auditLogService: AuditLogService,
    private readonly buddySearchService: BuddySearchService,
    private readonly authService: AuthService,
    private readonly usersService: UsersService,
    private readonly configService: ConfigService,
  ) {}

  /**
   * Admin list/detail avatars use private media — re-sign so the UI does not 401.
   * SUPPORT (MANAGE_USERS) must not receive emergency/medical diverProfile blobs.
   */
  private signedPublicUser(user: User, actorRole?: string | null) {
    const base = serializePublicUser(user);
    if (!canViewSensitiveUserPii(actorRole) && base.diverProfile) {
      const dp = { ...(base.diverProfile as Record<string, unknown>) };
      delete dp.emergency;
      delete dp.emergencyRev;
      delete dp.emergencyUpdatedAt;
      delete dp.expectedEmergencyRev;
      base.diverProfile = dp;
    }
    return withSignedAvatar(base, resolveJwtSecret(this.configService));
  }

  /**
   * SUPPORT/ADMIN must not ban, delete, or re-role SUPER_ADMIN (or peer staff).
   * Only SUPER_ADMIN may mutate lower-ranked staff accounts.
   */
  private async assertCanMutateUser(
    actorAdminId: string | undefined,
    target: User,
    opts?: { nextRole?: string; allowSelf?: boolean },
  ): Promise<void> {
    const actorId = String(actorAdminId ?? '').trim();
    if (!actorId) {
      throw new ForbiddenException('Admin actor required');
    }
    if (!opts?.allowSelf && actorId === target.id) {
      throw new ForbiddenException('Cannot mutate your own admin account this way');
    }
    const actor = await this.usersRepo.findOne({ where: { id: actorId } });
    if (!actor) {
      throw new ForbiddenException('Admin actor not found');
    }
    if (!canMutateTargetUserRole(actor.role, target.role)) {
      throw new ForbiddenException(
        'Insufficient privilege to mutate this staff account',
      );
    }
    if (opts?.nextRole !== undefined) {
      const next = String(opts.nextRole).trim();
      // Non–super-admins cannot grant any admin role; SUPER_ADMIN cannot grant
      // equal/higher (there is none higher) — block self-promotion to SUPER_ADMIN
      // by non–super and peer SUPER_ADMIN demotion-only via rank check above.
      if (isAdminRole(next)) {
        if (String(actor.role ?? '').toUpperCase() !== AdminRole.SUPER_ADMIN) {
          throw new ForbiddenException(
            'Only SUPER_ADMIN may assign staff roles',
          );
        }
        if (!canMutateTargetUserRole(actor.role, next)) {
          throw new ForbiddenException(
            'Cannot assign a role at or above your own',
          );
        }
      }
    }
  }

  async listUsers(params: {
    query?: string;
    status?: string;
    role?: string;
    limit?: number;
    offset?: number;
    actorRole?: string | null;
  }) {
    const limit = Math.min(Math.max(params.limit ?? 50, 1), 200);
    const offset = Math.max(params.offset ?? 0, 0);

    const qb = this.usersRepo
      .createQueryBuilder('u')
      .orderBy('u.createdAt', 'DESC')
      .skip(offset)
      .take(limit);

    if (params.query) {
      const pattern = `%${params.query.trim()}%`;
      qb.andWhere(
        '(LOWER(u.email) LIKE LOWER(:q) OR LOWER(u."firstName") LIKE LOWER(:q) OR LOWER(u."lastName") LIKE LOWER(:q) OR u.id::text = :exactId)',
        { q: pattern, exactId: params.query.trim() },
      );
    }
    if (params.status) {
      qb.andWhere('u."accountStatus" = :status', { status: params.status });
    }
    if (params.role) {
      qb.andWhere('u.role = :role', { role: params.role });
    }

    const [rows, total] = await qb.getManyAndCount();
    // On-read migrate legacy public avatars (same as users.findById /auth/me).
    const migrated = await Promise.all(
      rows.map((u) => this.usersService.migrateLegacyAvatarIfNeeded(u)),
    );
    return {
      items: migrated.map((u) => this.signedPublicUser(u, params.actorRole)),
      total,
      limit,
      offset,
    };
  }

  async updateStatus(
    userId: string,
    dto: UpdateUserStatusDto,
    actor: {
      adminId?: string;
      actorRole?: string | null;
      ip?: string;
      userAgent?: string;
      correlationId?: string;
    },
  ) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user) throw new NotFoundException('User not found');
    await this.assertCanMutateUser(actor.adminId, user);

    const before = { accountStatus: user.accountStatus, deletedAt: user.deletedAt ?? null };

    // DELETE must run full GDPR anonymize (PII scrub + media unlink), not a
    // status-only flip — compliance delete already did; status PATCH lagged.
    if (dto.status === UserAccountStatus.DELETED) {
      await this.usersService.anonymizeAccount(user, {
        ip: actor.ip ?? null,
        userAgent: actor.userAgent ?? null,
        correlationId: actor.correlationId ?? null,
      });
      const anonymized =
        (await this.usersRepo.findOne({ where: { id: userId } })) ?? user;
      const after = {
        accountStatus: anonymized.accountStatus,
        deletedAt: anonymized.deletedAt ?? null,
      };
      await this.auditLogService.write({
        adminId: actor.adminId ?? null,
        action: 'admin.user.status.update',
        targetType: 'user',
        targetId: userId,
        before,
        after,
        ip: actor.ip ?? null,
        device: actor.userAgent ?? null,
        reason: dto.reason ?? null,
        correlationId: actor.correlationId ?? null,
      });
      return this.signedPublicUser(anonymized, actor.actorRole);
    }

    // Never resurrect GDPR-deleted accounts via status PATCH (cleared deletedAt
    // + active previously made scrubbed rows login-eligible again).
    if (
      user.accountStatus === UserAccountStatus.DELETED ||
      user.deletedAt != null
    ) {
      throw new BadRequestException(
        'Deleted accounts cannot be restored via status update',
      );
    }

    user.accountStatus = dto.status;

    const saved = await this.usersRepo.save(user);
    // Ban/suspend/merge: kill refresh family + open chat sockets immediately.
    if (SESSION_KILL_STATUSES.has(dto.status)) {
      await this.buddySearchService.closeForUser(userId);
      await this.authService.revokeAllRefreshTokensForUser(userId);
      this.authService.emitSessionInvalidate(userId);
    }
    const after = { accountStatus: saved.accountStatus, deletedAt: saved.deletedAt ?? null };

    await this.auditLogService.write({
      adminId: actor.adminId ?? null,
      action: 'admin.user.status.update',
      targetType: 'user',
      targetId: userId,
      before,
      after,
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
      reason: dto.reason ?? null,
      correlationId: actor.correlationId ?? null,
    });

    return this.signedPublicUser(saved, actor.actorRole);
  }

  async updateRole(
    userId: string,
    dto: UpdateUserRoleDto,
    actor: {
      adminId?: string;
      actorRole?: string | null;
      ip?: string;
      userAgent?: string;
      correlationId?: string;
    },
  ) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user) throw new NotFoundException('User not found');
    await this.assertCanMutateUser(actor.adminId, user, { nextRole: dto.role });

    const before = { role: user.role };
    user.role = dto.role;
    const saved = await this.usersRepo.save(user);
    const after = { role: saved.role };

    await this.auditLogService.write({
      adminId: actor.adminId ?? null,
      action: 'admin.user.role.update',
      targetType: 'user',
      targetId: userId,
      before,
      after,
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
      reason: dto.reason ?? null,
      correlationId: actor.correlationId ?? null,
    });

    return this.signedPublicUser(saved, actor.actorRole);
  }

  async updateSubscription(
    userId: string,
    dto: UpdateUserSubscriptionDto,
    actor: {
      adminId?: string;
      actorRole?: string | null;
      ip?: string;
      userAgent?: string;
      correlationId?: string;
    },
  ) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user) throw new NotFoundException('User not found');

    const before = {
      subscriptionTier: user.subscriptionTier ?? null,
      subscriptionExpiresAt: user.subscriptionExpiresAt ?? null,
    };
    if (dto.subscriptionTier !== undefined) {
      (user as { subscriptionTier?: string | null }).subscriptionTier =
        dto.subscriptionTier;
    }
    if (dto.subscriptionExpiresAt !== undefined) {
      (user as { subscriptionExpiresAt?: Date | null }).subscriptionExpiresAt =
        dto.subscriptionExpiresAt === null
          ? null
          : new Date(dto.subscriptionExpiresAt);
    }
    const saved = await this.usersRepo.save(user);
    const after = {
      subscriptionTier: saved.subscriptionTier ?? null,
      subscriptionExpiresAt: saved.subscriptionExpiresAt ?? null,
    };

    await this.auditLogService.write({
      adminId: actor.adminId ?? null,
      action: 'admin.user.subscription.update',
      targetType: 'user',
      targetId: userId,
      before,
      after,
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
      reason: dto.reason,
      correlationId: actor.correlationId ?? null,
    });

    return this.signedPublicUser(saved, actor.actorRole);
  }
}
