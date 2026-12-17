import { Injectable, NotFoundException } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { AdminIntegrationEntity } from './entities/admin-integration.entity';
import { PatchIntegrationDto, UpsertIntegrationDto } from './dto/integration.dto';
import { AuditLogService } from './audit-log.service';

const SECRET_KEY_RE =
  /(secret|password|passwd|token|api[_-]?key|private[_-]?key|access[_-]?key|client[_-]?secret|webhook[_-]?secret)/i;

function redactConfig(
  config: Record<string, unknown> | null | undefined,
): Record<string, unknown> | null {
  if (!config || typeof config !== 'object') return config ?? null;
  const out: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(config)) {
    if (SECRET_KEY_RE.test(key)) {
      out[key] = value == null || value === '' ? value : '[REDACTED]';
      continue;
    }
    if (value && typeof value === 'object' && !Array.isArray(value)) {
      out[key] = redactConfig(value as Record<string, unknown>);
    } else {
      out[key] = value;
    }
  }
  return out;
}

function publicIntegration(row: AdminIntegrationEntity) {
  return {
    ...row,
    config: redactConfig(
      row.config as Record<string, unknown> | null | undefined,
    ),
  };
}

@Injectable()
export class AdminIntegrationsService {
  constructor(
    @InjectRepository(AdminIntegrationEntity)
    private readonly repo: Repository<AdminIntegrationEntity>,
    private readonly audit: AuditLogService,
  ) {}

  async list() {
    const items = await this.repo.find({ order: { key: 'ASC' } });
    return { items: items.map(publicIntegration) };
  }

  async getOne(id: string) {
    const row = await this.repo.findOne({ where: { id } });
    if (!row) throw new NotFoundException('Integration not found');
    return publicIntegration(row);
  }

  async upsert(
    dto: UpsertIntegrationDto,
    actor: { adminId?: string; ip?: string; userAgent?: string },
  ) {
    let row = await this.repo.findOne({ where: { key: dto.key } });
    if (!row) {
      row = this.repo.create({
        key: dto.key,
        displayName: dto.displayName,
        enabled: dto.enabled ?? false,
        config: dto.config ?? null,
      });
    } else {
      row.displayName = dto.displayName;
      if (dto.enabled !== undefined) row.enabled = dto.enabled;
      if (dto.config !== undefined) row.config = dto.config;
    }
    const saved = await this.repo.save(row);
    await this.audit.write({
      adminId: actor.adminId ?? null,
      action: 'admin.integration.upsert',
      targetType: 'integration',
      targetId: saved.id,
      after: { key: saved.key, enabled: saved.enabled },
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
    });
    return publicIntegration(saved);
  }

  async patch(
    id: string,
    dto: PatchIntegrationDto,
    actor: { adminId?: string; ip?: string; userAgent?: string },
  ) {
    const row = await this.repo.findOne({ where: { id } });
    if (!row) throw new NotFoundException('Integration not found');
    const before = {
      key: row.key,
      displayName: row.displayName,
      enabled: row.enabled,
      lastCheckStatus: row.lastCheckStatus,
    };
    if (dto.displayName !== undefined) row.displayName = dto.displayName;
    if (dto.enabled !== undefined) row.enabled = dto.enabled;
    if (dto.config !== undefined) row.config = dto.config;
    if (dto.lastCheckStatus !== undefined) row.lastCheckStatus = dto.lastCheckStatus;
    const saved = await this.repo.save(row);
    await this.audit.write({
      adminId: actor.adminId ?? null,
      action: 'admin.integration.patch',
      targetType: 'integration',
      targetId: id,
      before,
      after: {
        key: saved.key,
        displayName: saved.displayName,
        enabled: saved.enabled,
        lastCheckStatus: saved.lastCheckStatus,
      },
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
    });
    return publicIntegration(saved);
  }

  async remove(
    id: string,
    actor: { adminId?: string; ip?: string; userAgent?: string; reason?: string },
  ) {
    const row = await this.repo.findOne({ where: { id } });
    if (!row) throw new NotFoundException('Integration not found');
    await this.repo.remove(row);
    await this.audit.write({
      adminId: actor.adminId ?? null,
      action: 'admin.integration.delete',
      targetType: 'integration',
      targetId: id,
      before: row as unknown as Record<string, unknown>,
      ip: actor.ip ?? null,
      device: actor.userAgent ?? null,
      reason: actor.reason ?? null,
    });
    return { ok: true, id };
  }
}
