import {
  Injectable,
  ServiceUnavailableException,
} from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { AdminDataJobEntity } from './entities/admin-data-job.entity';
import { CreateDataJobDto } from './dto/create-data-job.dto';
import { AuditLogService } from './audit-log.service';

@Injectable()
export class AdminDataJobsService {
  constructor(
    @InjectRepository(AdminDataJobEntity)
    private readonly jobsRepo: Repository<AdminDataJobEntity>,
    private readonly auditLogService: AuditLogService,
  ) {}

  list(limit = 100) {
    return this.jobsRepo.find({
      order: { createdAt: 'DESC' },
      take: Math.min(Math.max(limit, 1), 500),
    });
  }

  async create(_dto: CreateDataJobDto, _actor: any) {
    // No background worker exists yet — refuse rather than enqueue forever-queued jobs.
    throw new ServiceUnavailableException(
      'Data import/export jobs are not enabled on this deployment (no worker)',
    );
  }
}
