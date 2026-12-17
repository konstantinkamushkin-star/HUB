import {
  ForbiddenException,
  forwardRef,
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { AdminComplianceRequestEntity } from './entities/admin-compliance-request.entity';
import { CreateComplianceRequestDto } from './dto/create-compliance-request.dto';
import { UpdateComplianceRequestDto } from './dto/update-compliance-request.dto';
import { AuditLogService } from './audit-log.service';
import { User } from '../users/entities/user.entity';
import { FeedPost } from '../feed/entities/feed-post.entity';
import { FeedPostComment } from '../feed/entities/feed-post-comment.entity';
import { DiveLogEntity } from '../dive-logs/entities/dive-log.entity';
import { UsersService } from '../users/users.service';
import {
  canMutateTargetUserRole,
  canViewSensitiveUserPii,
} from '../auth/rbac/admin-roles';

/** Fields that must never appear in GDPR export payloads. */
const EXPORT_SECRET_KEYS = [
  'password',
  'passwordResetCode',
  'passwordResetExpires',
  'emailChangeCode',
  'emailChangeExpires',
  'oauthLinkCode',
  'oauthLinkExpires',
  'oauthLinkProvider',
  'oauthLinkSub',
  'accountDeleteCode',
  'accountDeleteExpires',
  'adminTotpSecret',
  'appleSub',
  'googleSub',
] as const;

function scrubEmergencyFromDiverProfile(
  diverProfile: unknown,
): Record<string, unknown> | null {
  if (!diverProfile || typeof diverProfile !== 'object' || Array.isArray(diverProfile)) {
    return diverProfile as Record<string, unknown> | null;
  }
  const dp = { ...(diverProfile as Record<string, unknown>) };
  delete dp.emergency;
  delete dp.emergencyRev;
  delete dp.emergencyUpdatedAt;
  delete dp.expectedEmergencyRev;
  return dp;
}

function toExportSafeUser(
  user: User | null,
  opts?: { includeEmergency?: boolean },
): Record<string, unknown> | null {
  if (!user) return null;
  const out: Record<string, unknown> = { ...user };
  for (const key of EXPORT_SECRET_KEYS) {
    delete out[key];
  }
  if (opts?.includeEmergency === false && out.diverProfile) {
    out.diverProfile = scrubEmergencyFromDiverProfile(out.diverProfile);
  }
  return out;
}

@Injectable()
export class AdminComplianceService {
  constructor(
    @InjectRepository(AdminComplianceRequestEntity)
    private readonly requestsRepo: Repository<AdminComplianceRequestEntity>,
    @InjectRepository(User)
    private readonly usersRepo: Repository<User>,
    @InjectRepository(FeedPost)
    private readonly postsRepo: Repository<FeedPost>,
    @InjectRepository(FeedPostComment)
    private readonly commentsRepo: Repository<FeedPostComment>,
    @InjectRepository(DiveLogEntity)
    private readonly logsRepo: Repository<DiveLogEntity>,
    private readonly auditLogService: AuditLogService,
    @Inject(forwardRef(() => UsersService))
    private readonly usersService: UsersService,
  ) {}

  async list(limit = 100, actorRole?: string | null) {
    const rows = await this.requestsRepo.find({
      order: { createdAt: 'DESC' },
      take: Math.min(Math.max(limit, 1), 500),
    });
    const includeEmergency = canViewSensitiveUserPii(actorRole);
    // Scrub secrets from historically stored export payloads (pre-fix rows).
    // SUPPORT must not read emergency/medical blobs from completed exports.
    for (const row of rows) {
      if (
        row.type === 'export_data' &&
        row.payload &&
        typeof row.payload === 'object' &&
        !Array.isArray(row.payload)
      ) {
        const payload = row.payload as Record<string, unknown>;
        if (payload.user && typeof payload.user === 'object') {
          payload.user = toExportSafeUser(payload.user as User, {
            includeEmergency,
          });
        }
      }
    }
    return rows;
  }

  async create(dto: CreateComplianceRequestDto, actor: any) {
    const row = this.requestsRepo.create({
      userId: dto.userId,
      type: dto.type,
      reason: dto.reason ?? null,
      status: 'pending',
      payload: null,
      handledByAdminId: null,
    });
    const saved = await this.requestsRepo.save(row);
    await this.auditLogService.write({
      adminId: actor?.adminId ?? null,
      action: 'admin.compliance_request.create',
      targetType: 'compliance_request',
      targetId: saved.id,
      after: { userId: saved.userId, type: saved.type, status: saved.status },
      reason: dto.reason ?? null,
      ip: actor?.ip ?? null,
      device: actor?.userAgent ?? null,
      correlationId: actor?.correlationId ?? null,
    });
    return saved;
  }

  async update(id: string, dto: UpdateComplianceRequestDto, actor: any) {
    const row = await this.requestsRepo.findOne({ where: { id } });
    if (!row) throw new NotFoundException('Compliance request not found');
    const before = { status: row.status, reason: row.reason };
    row.status = dto.status;
    row.reason = dto.reason ?? row.reason;
    row.handledByAdminId = actor?.adminId ?? null;

    if (dto.status === 'completed' && row.type === 'export_data') {
      // Full export includes emergency/medical — ADMIN/SUPER_ADMIN only.
      if (!canViewSensitiveUserPii(actor?.actorRole)) {
        throw new ForbiddenException(
          'Only ADMIN or SUPER_ADMIN may complete data exports',
        );
      }
      row.payload = await this.buildUserExportPayload(row.userId);
    }
    if (dto.status === 'completed' && row.type === 'delete_data') {
      await this.performUserDelete(row.userId, actor);
      row.payload = { deleted: true, deletedAt: new Date().toISOString() };
    }

    const saved = await this.requestsRepo.save(row);
    await this.auditLogService.write({
      adminId: actor?.adminId ?? null,
      action: 'admin.compliance_request.update',
      targetType: 'compliance_request',
      targetId: saved.id,
      before,
      after: { status: saved.status, reason: saved.reason },
      reason: dto.reason ?? null,
      ip: actor?.ip ?? null,
      device: actor?.userAgent ?? null,
      correlationId: actor?.correlationId ?? null,
    });
    return saved;
  }

  private async buildUserExportPayload(userId: string) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    const posts = await this.postsRepo.count({ where: { userId } });
    const comments = await this.commentsRepo.count({ where: { userId } });
    const logs = await this.logsRepo.count({ where: { userId } });

    return {
      generatedAt: new Date().toISOString(),
      user: toExportSafeUser(user, { includeEmergency: true }),
      stats: { posts, comments, logs },
    };
  }

  private async performUserDelete(userId: string, actor: any) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user) return;
    const actorId = String(actor?.adminId ?? '').trim();
    if (!actorId) {
      throw new ForbiddenException('Admin actor required');
    }
    if (actorId === user.id) {
      throw new ForbiddenException('Cannot delete your own admin account this way');
    }
    const actorUser = await this.usersRepo.findOne({ where: { id: actorId } });
    if (!actorUser || !canMutateTargetUserRole(actorUser.role, user.role)) {
      throw new ForbiddenException(
        'Insufficient privilege to delete this staff account',
      );
    }
    await this.usersService.anonymizeAccount(user, {
      ip: actor?.ip ?? null,
      userAgent: actor?.userAgent ?? null,
      correlationId: actor?.correlationId ?? null,
    });
  }
}
