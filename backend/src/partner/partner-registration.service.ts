import {
  Injectable,
  BadRequestException,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { Point } from 'geojson';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { AdminVerificationRequestEntity } from '../admin/entities/admin-verification-request.entity';
import { AuditLogService } from '../admin/audit-log.service';
import { MailService } from '../mail/mail.service';
import { SubmitPartnerRegistrationDto } from './dto/submit-partner-registration.dto';
import { DiveCenterStatus, VerificationStatus } from '../common/statuses';
import { MediaService } from '../media/media.service';
import { PartnerRegistrationSessionService } from './partner-registration-session.service';

@Injectable()
export class PartnerRegistrationService {
  private readonly logger = new Logger(PartnerRegistrationService.name);

  constructor(
    @InjectRepository(DiveCenterEntity)
    private readonly centersRepo: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private readonly shopsRepo: Repository<ShopEntity>,
    @InjectRepository(AdminVerificationRequestEntity)
    private readonly requestsRepo: Repository<AdminVerificationRequestEntity>,
    private readonly auditLogService: AuditLogService,
    private readonly mailService: MailService,
    private readonly media: MediaService,
    private readonly regSessions: PartnerRegistrationSessionService,
  ) {}

  async submit(
    dto: SubmitPartnerRegistrationDto,
    opts?: { clientBind?: string | null },
  ) {
    // Honeypot: filled by bots — acknowledge without writing anything.
    // Response must look like success (no `honeypot` flag) so scrapers cannot
    // train on the discriminator.
    if (String(dto.companyUrl ?? '').trim()) {
      this.logger.warn(
        `Partner registration honeypot trip for ${dto.contactEmail?.trim() || '(no email)'}`,
      );
      return {
        message:
          'Заявка отправлена. Супер-администратор проверит данные в разделе «Верификация».',
        verificationRequestId: '00000000-0000-4000-8000-000000000000',
      };
    }
    if (dto.claimDiveCenterId && dto.claimShopId) {
      throw new BadRequestException('Укажите только одну карточку для заявки');
    }
    const isClaim = Boolean(dto.claimDiveCenterId || dto.claimShopId);
    dto.proofDocumentUrl = await this.normalizeProofDocumentUrl(
      dto.proofDocumentUrl,
    );
    const proofName = this.extractPrivateProofFilename(dto.proofDocumentUrl);
    // Ownership claims must include a private proof bound to the email OTP session.
    if (isClaim && !proofName) {
      throw new BadRequestException(
        'Ownership claim requires an uploaded proof document',
      );
    }
    await this.regSessions.assertProofOwnedBySession(
      dto.registrationSessionToken,
      proofName,
      dto.contactEmail,
      { clientBind: opts?.clientBind },
    );

    let result: Record<string, unknown>;
    let listingName = dto.name.trim();

    if (dto.claimDiveCenterId) {
      const center = await this.centersRepo.findOne({
        where: { id: dto.claimDiveCenterId },
      });
      if (!center) {
        throw new NotFoundException('Дайв-центр не найден');
      }
      listingName = center.name;
      result = await this.claimExistingDiveCenter(dto, center);
    } else if (dto.claimShopId) {
      const shop = await this.shopsRepo.findOne({
        where: { id: dto.claimShopId },
      });
      if (!shop) {
        throw new NotFoundException('Магазин не найден');
      }
      listingName = shop.name;
      result = await this.claimExistingShop(dto, shop);
    } else if (dto.kind === 'dive_center') {
      if (dto.latitude == null || dto.longitude == null) {
        throw new BadRequestException('Укажите широту и долготу для дайв-центра');
      }
      result = await this.createDiveCenter(dto);
    } else {
      const shopType = dto.shopType ?? 'offline';
      if (
        shopType === 'offline' &&
        (dto.latitude == null || dto.longitude == null)
      ) {
        throw new BadRequestException('Для офлайн-магазина укажите координаты');
      }
      result = await this.createShop(dto, shopType);
    }

    void this.notifyApplicant(dto, listingName, isClaim);
    return result;
  }

  private async notifyApplicant(
    dto: SubmitPartnerRegistrationDto,
    listingName: string,
    isClaim: boolean,
  ): Promise<void> {
    try {
      await this.mailService.sendPartnerApplicationReceived({
        to: dto.contactEmail.trim(),
        businessName: listingName,
        kind: dto.kind,
        isClaim,
      });
    } catch (err) {
      this.logger.warn(
        `Partner confirmation email failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
    }
  }

  private async claimExistingDiveCenter(
    dto: SubmitPartnerRegistrationDto,
    center: DiveCenterEntity,
  ) {
    const verification = await this.createVerificationRequest({
      targetType: 'dive_center',
      targetId: center.id,
      documents: this.snapshotDocuments(dto, {
        entityLabel: 'dive_center',
        claim: true,
        listingName: center.name,
        proofDocumentUrl: dto.proofDocumentUrl ?? null,
      }),
    });

    return {
      message:
        'Заявка принята. Мы свяжемся с вами после проверки документов о владении.',
      diveCenterId: center.id,
      verificationRequestId: verification.id,
    };
  }

  private async claimExistingShop(
    dto: SubmitPartnerRegistrationDto,
    shop: ShopEntity,
  ) {
    const verification = await this.createVerificationRequest({
      targetType: 'shop',
      targetId: shop.id,
      documents: this.snapshotDocuments(dto, {
        entityLabel: 'shop',
        claim: true,
        listingName: shop.name,
        proofDocumentUrl: dto.proofDocumentUrl ?? null,
      }),
    });

    return {
      message:
        'Заявка принята. Мы свяжемся с вами после проверки документов о владении.',
      shopId: shop.id,
      verificationRequestId: verification.id,
    };
  }

  private async createDiveCenter(dto: SubmitPartnerRegistrationDto) {
    const lat = dto.latitude!;
    const lng = dto.longitude!;
    const location: Point = { type: 'Point', coordinates: [lng, lat] };

    const center = this.centersRepo.create({
      name: dto.name.trim(),
      description: dto.description?.trim() ?? '',
      location,
      country: dto.country.trim(),
      city: dto.city.trim(),
      address: dto.address?.trim() ?? '',
      email: dto.contactEmail.trim(),
      phone: dto.contactPhone.trim(),
      website: dto.website?.trim() || null,
      status: DiveCenterStatus.PENDING,
      verification_status: VerificationStatus.PENDING,
      is_active: false,
    });
    const saved = await this.centersRepo.save(center);

    const verification = await this.createVerificationRequest({
      targetType: 'dive_center',
      targetId: saved.id,
      documents: this.snapshotDocuments(dto, {
        entityLabel: 'dive_center',
        proofDocumentUrl: dto.proofDocumentUrl ?? null,
      }),
    });

    return {
      message:
        'Заявка принята. После проверки супер-администратором организация будет активирована в каталоге.',
      diveCenterId: saved.id,
      verificationRequestId: verification.id,
    };
  }

  private async createShop(
    dto: SubmitPartnerRegistrationDto,
    shopType: 'offline' | 'online',
  ) {
    const lat = dto.latitude;
    const lng = dto.longitude;
    const location: Point | null =
      lat != null && lng != null
        ? { type: 'Point', coordinates: [lng, lat] }
        : null;

    const shop = this.shopsRepo.create({
      name: dto.name.trim(),
      description: dto.description?.trim() ?? null,
      type: shopType,
      country: dto.country.trim(),
      city: dto.city.trim(),
      address: dto.address?.trim() ?? null,
      email: dto.contactEmail.trim(),
      phone: dto.contactPhone.trim(),
      website: dto.website?.trim() || null,
      location,
      verification_status: VerificationStatus.PENDING,
      is_active: false,
    });
    const saved = await this.shopsRepo.save(shop);

    const verification = await this.createVerificationRequest({
      targetType: 'shop',
      targetId: saved.id,
      documents: this.snapshotDocuments(dto, {
        entityLabel: 'shop',
        shopType,
        proofDocumentUrl: dto.proofDocumentUrl ?? null,
      }),
    });

    return {
      message:
        'Заявка принята. После проверки супер-администратором магазин будет активирован в каталоге.',
      shopId: saved.id,
      verificationRequestId: verification.id,
    };
  }

  private extractPrivateProofFilename(
    url?: string | null,
  ): string | null {
    const raw = (url || '').trim();
    if (!raw) return null;
    let pathname = raw;
    try {
      if (/^https?:\/\//i.test(raw)) {
        pathname = new URL(raw).pathname || '';
      }
    } catch {
      return null;
    }
    const m = pathname.match(
      /\/api\/v1\/partner-registrations\/proofs\/([a-f0-9-]{36}\.(jpe?g|png|webp|pdf))$/i,
    );
    return m?.[1] ?? null;
  }

  private assertProofDocumentUrl(url?: string): void {
    const raw = url?.trim();
    if (!raw) {
      return;
    }
    // Preferred private proofs + legacy public media (relative or absolute).
    const ok =
      /^\/api\/v1\/partner-registrations\/proofs\/[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(
        raw,
      ) ||
      /^\/api\/media\/files\/[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(raw) ||
      !!this.media.extractLegacyPublicProofName(raw);
    if (!ok) {
      throw new BadRequestException('Invalid proofDocumentUrl');
    }
  }

  /**
   * Prefer private proof URLs. Legacy `/api/media/files/...` proofs are moved
   * into `uploads/private/partner-proofs` so they stop being world-readable.
   */
  private async normalizeProofDocumentUrl(
    url?: string,
  ): Promise<string | undefined> {
    const raw = url?.trim();
    if (!raw) {
      return undefined;
    }
    this.assertProofDocumentUrl(raw);
    const legacyName = this.media.extractLegacyPublicProofName(raw);
    if (!legacyName) {
      return raw;
    }
    try {
      const moved =
        await this.media.migratePublicMediaProofToPrivate(legacyName);
      this.logger.log(
        `Migrated legacy partner proof ${legacyName} → private storage`,
      );
      return moved.url;
    } catch (e) {
      this.logger.warn(
        `Failed to migrate legacy proof ${legacyName}: ${
          e instanceof Error ? e.message : String(e)
        }`,
      );
      throw new BadRequestException(
        'Proof document not found or could not be secured',
      );
    }
  }

  private snapshotDocuments(
    dto: SubmitPartnerRegistrationDto,
    extra: Record<string, unknown>,
  ): Record<string, unknown> {
    return {
      source: 'public_partner_registration',
      submittedAt: new Date().toISOString(),
      kind: dto.kind,
      name: dto.name,
      description: dto.description ?? null,
      contactEmail: dto.contactEmail,
      contactPhone: dto.contactPhone,
      country: dto.country,
      city: dto.city,
      address: dto.address ?? null,
      website: dto.website ?? null,
      shopType: dto.shopType ?? null,
      latitude: dto.latitude ?? null,
      longitude: dto.longitude ?? null,
      claimDiveCenterId: dto.claimDiveCenterId ?? null,
      claimShopId: dto.claimShopId ?? null,
      proofDocumentUrl: dto.proofDocumentUrl ?? null,
      personalDataConsent: dto.personalDataConsent,
      personalDataConsentText: dto.personalDataConsentText,
      personalDataConsentAcceptedAt: new Date().toISOString(),
      ...extra,
    };
  }

  private async createVerificationRequest(params: {
    targetType: string;
    targetId: string;
    documents: Record<string, unknown>;
  }) {
    const existing = await this.requestsRepo.findOne({
      where: { targetType: params.targetType, targetId: params.targetId },
      order: { createdAt: 'DESC' },
    });
    const row = this.requestsRepo.create({
      targetType: params.targetType,
      targetId: params.targetId,
      status: 'pending',
      attemptNumber: (existing?.attemptNumber ?? 0) + 1,
      documents: params.documents,
      decisionNote: null,
      handledByAdminId: null,
      history: [],
    });
    const saved = await this.requestsRepo.save(row);
    await this.auditLogService.write({
      adminId: null,
      action: 'public.partner_registration',
      targetType: params.targetType,
      targetId: params.targetId,
      after: {
        requestId: saved.id,
        status: saved.status,
        attempt: saved.attemptNumber,
      },
      ip: null,
      device: null,
      correlationId: null,
    });
    return saved;
  }
}
