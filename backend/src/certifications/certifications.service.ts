import {
  ConflictException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { User } from '../users/entities/user.entity';
import { FriendsService } from '../friends/friends.service';
import { privacyAllows } from '../common/diver-profile.util';
import { normalizeStoredMediaUrl } from '../common/media-url.util';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { withFreshPrivateMediaSignature } from '../media/media-signed-url.util';
import { MediaService } from '../media/media.service';
import {
  CertificationVerificationStatus,
  UserCertificationEntity,
} from './entities/user-certification.entity';
import { CreateCertificationDto } from './dto/create-certification.dto';
import { UpdateCertificationDto } from './dto/update-certification.dto';

export type CertificationResponse = {
  id: string;
  agency: string;
  level: string;
  cardImageUrl: string | null;
  issueDate: string | null;
  instructorNumber: string | null;
  certificateNumber: string | null;
  verificationStatus: CertificationVerificationStatus;
};

function parseIssueDate(raw: string): Date {
  const d = new Date(raw);
  if (Number.isNaN(d.getTime())) {
    return new Date();
  }
  return d;
}

function sameCalendarDay(a: Date, b: Date): boolean {
  return (
    a.getUTCFullYear() === b.getUTCFullYear() &&
    a.getUTCMonth() === b.getUTCMonth() &&
    a.getUTCDate() === b.getUTCDate()
  );
}

function normalizeCertNumber(raw: string | null | undefined): string | null {
  const trimmed = raw?.trim() ?? '';
  if (!trimmed) return null;
  return trimmed.replace(/^#+/, '').toUpperCase();
}

@Injectable()
export class CertificationsService {
  constructor(
    @InjectRepository(UserCertificationEntity)
    private readonly repo: Repository<UserCertificationEntity>,
    @InjectRepository(User)
    private readonly userRepo: Repository<User>,
    private readonly friendsService: FriendsService,
    private readonly configService: ConfigService,
    private readonly mediaService: MediaService,
  ) {}

  private mediaSecret(): string {
    return resolveJwtSecret(this.configService);
  }

  /**
   * Friends with showCertificationLevel see agency/level only.
   * Card scan + cert/instructor numbers are self-only (ID-document PII).
   */
  private toResponse(
    row: UserCertificationEntity,
    opts?: { redactSensitive?: boolean },
  ): CertificationResponse {
    const redact = opts?.redactSensitive === true;
    return {
      id: row.id,
      agency: row.agency,
      level: row.level,
      cardImageUrl: redact
        ? null
        : withFreshPrivateMediaSignature(row.cardImageUrl, this.mediaSecret(), {
            ownerUserId: row.userId,
          }),
      issueDate: row.issueDate ? row.issueDate.toISOString() : null,
      instructorNumber: redact ? null : row.instructorNumber,
      certificateNumber: redact ? null : row.certificateNumber,
      verificationStatus: row.verificationStatus,
    };
  }

  private assertOwner(userId: string, currentUserId: string) {
    if (userId !== currentUserId) {
      throw new ForbiddenException('You can only manage your own certifications');
    }
  }

  private async assertCanViewCerts(
    targetUserId: string,
    viewerId: string,
  ): Promise<void> {
    if (targetUserId === viewerId) {
      return;
    }
    const friendIds = await this.friendsService.listFriendUserIds(viewerId);
    if (!friendIds.includes(targetUserId)) {
      throw new ForbiddenException('Certifications are visible to friends only');
    }
    const user = await this.userRepo.findOne({ where: { id: targetUserId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }
    if (!privacyAllows(user, 'showCertificationLevel', true)) {
      throw new ForbiddenException('User hid certification details');
    }
  }

  /** Persist private path when a legacy public cert-card URL is still stored. */
  private async migrateCardImageIfNeeded(
    row: UserCertificationEntity,
  ): Promise<UserCertificationEntity> {
    const raw = row.cardImageUrl?.trim();
    if (!raw) return row;
    const next = await this.mediaService.ensurePrivateUserMediaUrl(raw);
    if (!next || next === raw) return row;
    row.cardImageUrl = next;
    return this.repo.save(row);
  }

  private async normalizeIncomingCardUrl(
    raw: string | null | undefined,
    ownerUserId: string,
  ): Promise<string | null> {
    const trimmed = raw?.trim() ?? '';
    if (!trimmed) return null;
    const normalized = normalizeStoredMediaUrl(trimmed);
    // Require uid-bound signed proof for private cards (blocks planting a
    // peer's avatar/private UUID). Public paths may migrate to private.
    const asserted = await this.mediaService.assertOwnedAttachableMediaUrl(
      normalized,
      ownerUserId,
    );
    return (
      (await this.mediaService.ensurePrivateUserMediaUrl(asserted)) ?? asserted
    );
  }

  async list(userId: string, currentUserId: string): Promise<CertificationResponse[]> {
    await this.assertCanViewCerts(userId, currentUserId);
    const isSelf = userId === currentUserId;
    const rows = await this.repo.find({
      where: { userId },
      order: { issueDate: 'DESC', createdAt: 'DESC' },
    });
    const migrated = isSelf
      ? await Promise.all(rows.map((row) => this.migrateCardImageIfNeeded(row)))
      : rows;
    return migrated.map((row) =>
      this.toResponse(row, { redactSensitive: !isSelf }),
    );
  }

  async create(
    userId: string,
    currentUserId: string,
    dto: CreateCertificationDto,
  ): Promise<CertificationResponse> {
    this.assertOwner(userId, currentUserId);
    await this.assertNotDuplicate(userId, dto);
    // Clients must not self-mark VERIFIED/REJECTED — only admin/verification flows.
    const row = this.repo.create({
      userId,
      agency: dto.agency.trim(),
      level: dto.level.trim(),
      cardImageUrl: await this.normalizeIncomingCardUrl(
        dto.cardImageUrl,
        userId,
      ),
      issueDate: parseIssueDate(dto.issueDate),
      instructorNumber: dto.instructorNumber?.trim() || null,
      certificateNumber: normalizeCertNumber(dto.certificateNumber),
      verificationStatus: 'PENDING',
    });
    const saved = await this.repo.save(row);
    return this.toResponse(saved);
  }

  private async assertNotDuplicate(userId: string, dto: CreateCertificationDto): Promise<void> {
    const certNumber = normalizeCertNumber(dto.certificateNumber);
    if (certNumber) {
      const byNumber = await this.repo.findOne({
        where: { userId, certificateNumber: certNumber },
      });
      if (byNumber) {
        throw new ConflictException('Certification with this certificate number already exists');
      }
      return;
    }

    const agency = dto.agency.trim();
    const level = dto.level.trim();
    const issueDate = parseIssueDate(dto.issueDate);
    const candidates = await this.repo.find({ where: { userId, agency, level } });
    if (candidates.some((row) => row.issueDate && sameCalendarDay(row.issueDate, issueDate))) {
      throw new ConflictException(
        'A certification with the same organization, level, and issue date already exists',
      );
    }
  }

  async update(
    certificationId: string,
    currentUserId: string,
    dto: UpdateCertificationDto,
  ): Promise<CertificationResponse> {
    const row = await this.repo.findOne({ where: { id: certificationId } });
    if (!row) {
      throw new NotFoundException('Certification not found');
    }
    this.assertOwner(row.userId, currentUserId);

    const nextAgency = dto.agency !== undefined ? dto.agency.trim() : row.agency;
    const nextLevel = dto.level !== undefined ? dto.level.trim() : row.level;
    const nextIssueDate =
      dto.issueDate !== undefined ? parseIssueDate(dto.issueDate) : row.issueDate;
    const nextCertNumber =
      dto.certificateNumber !== undefined
        ? normalizeCertNumber(dto.certificateNumber)
        : row.certificateNumber;

    await this.assertNotDuplicateOnUpdate(row.userId, certificationId, {
      agency: nextAgency,
      level: nextLevel,
      issueDate: nextIssueDate,
      certificateNumber: nextCertNumber,
    });

    const priorAgency = row.agency;
    const priorLevel = row.level;
    const priorIssue = row.issueDate;
    const priorCertNumber = row.certificateNumber;
    const priorCard = row.cardImageUrl;
    const priorInstructor = row.instructorNumber;

    if (dto.agency !== undefined) row.agency = nextAgency;
    if (dto.level !== undefined) row.level = nextLevel;
    if (dto.issueDate !== undefined) row.issueDate = nextIssueDate;
    if (dto.instructorNumber !== undefined) {
      row.instructorNumber = dto.instructorNumber?.trim() || null;
    }
    if (dto.cardImageUrl !== undefined) {
      row.cardImageUrl = await this.normalizeIncomingCardUrl(
        dto.cardImageUrl,
        row.userId,
      );
    }
    if (dto.certificateNumber !== undefined) {
      row.certificateNumber = nextCertNumber;
    }

    // Material edits must drop VERIFIED/REJECTED — otherwise a user can swap
    // card/details on an already-verified cert and keep the trust badge.
    const issueChanged =
      (row.issueDate == null) !== (priorIssue == null) ||
      (row.issueDate != null &&
        priorIssue != null &&
        !sameCalendarDay(row.issueDate, priorIssue));
    const materialChanged =
      row.agency !== priorAgency ||
      row.level !== priorLevel ||
      issueChanged ||
      (row.certificateNumber ?? null) !== (priorCertNumber ?? null) ||
      (row.cardImageUrl ?? null) !== (priorCard ?? null) ||
      (row.instructorNumber ?? null) !== (priorInstructor ?? null);
    if (materialChanged && row.verificationStatus !== 'PENDING') {
      row.verificationStatus = 'PENDING';
    }

    const saved = await this.repo.save(row);
    return this.toResponse(saved);
  }

  private async assertNotDuplicateOnUpdate(
    userId: string,
    certificationId: string,
    next: {
      agency: string;
      level: string;
      issueDate: Date | null;
      certificateNumber: string | null;
    },
  ): Promise<void> {
    if (next.certificateNumber) {
      const byNumber = await this.repo.findOne({
        where: { userId, certificateNumber: next.certificateNumber },
      });
      if (byNumber && byNumber.id !== certificationId) {
        throw new ConflictException('Certification with this certificate number already exists');
      }
      return;
    }

    const candidates = await this.repo.find({
      where: { userId, agency: next.agency, level: next.level },
    });
    if (
      next.issueDate &&
      candidates.some(
        (row) =>
          row.id !== certificationId &&
          row.issueDate &&
          sameCalendarDay(row.issueDate, next.issueDate!),
      )
    ) {
      throw new ConflictException(
        'A certification with the same organization, level, and issue date already exists',
      );
    }
  }

  async delete(certificationId: string, currentUserId: string): Promise<void> {
    const row = await this.repo.findOne({ where: { id: certificationId } });
    if (!row) {
      throw new NotFoundException('Certification not found');
    }
    this.assertOwner(row.userId, currentUserId);
    await this.repo.remove(row);
  }
}
