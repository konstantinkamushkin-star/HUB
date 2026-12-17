import {
  Controller,
  Get,
  HttpStatus,
  HttpException,
  Inject,
} from '@nestjs/common';
import { SkipThrottle } from '@nestjs/throttler';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import { CACHE_MANAGER } from '@nestjs/cache-manager';
import { Cache } from 'cache-manager';
import { RuAccountService } from './ru-accounts/ru-account.service';

type HealthBody = {
  status: string;
  timestamp: string;
  db: string;
  cache: string;
  ruDb: string;
};

@Controller()
export class AppController {
  constructor(
    @InjectDataSource() private dataSource: DataSource,
    @Inject(CACHE_MANAGER) private cacheManager: Cache,
    private readonly ruAccounts: RuAccountService,
  ) {}

  @Get()
  getHello() {
    return {
      message: 'DiveHub backend API',
      note: 'Это только REST API. Админ-панель — отдельное приложение admin-web (обычно порт 3001).',
      try: {
        apiInfo: 'GET /api',
        health: 'GET /api/health',
        healthLive: 'GET /api/health/live',
        healthReady: 'GET /api/health/ready',
        privacyHtml: 'GET /privacy',
        agreementHtml: 'GET /agreement',
        authLogin: 'POST /api/auth/login',
        adminExample: 'GET /api/admin/dashboard/overview (Bearer JWT)',
      },
    };
  }

  /** Process is up — for LB liveness; never checks deps. */
  @SkipThrottle()
  @Get('health/live')
  live() {
    return { status: 'ok', timestamp: new Date().toISOString() };
  }

  /** Full readiness (db + cache + optional ruDb). Same semantics as `/health`. */
  @SkipThrottle()
  @Get('health/ready')
  async ready() {
    return this.probeReady();
  }

  @SkipThrottle()
  @Get('health')
  async health() {
    return this.probeReady();
  }

  private async probeReady(): Promise<HealthBody> {
    const health: HealthBody = {
      status: 'healthy',
      timestamp: new Date().toISOString(),
      db: 'unknown',
      cache: 'unknown',
      ruDb: 'disabled',
    };

    try {
      await this.dataSource.query('SELECT 1');
      health.db = 'up';
    } catch {
      health.db = 'down';
      health.status = 'unhealthy';
    }

    try {
      await this.cacheManager.get('health-check');
      health.cache = 'up';
    } catch {
      health.cache = 'down';
      // Production boots with Redis; a dead cache means half-dead API.
      health.status = 'unhealthy';
    }

    if (this.ruAccounts.enabled) {
      try {
        await this.ruAccounts.ping();
        health.ruDb = 'up';
      } catch {
        health.ruDb = 'down';
        if (process.env.RU_DB_REQUIRED === 'true') {
          health.status = 'unhealthy';
        }
      }
    }

    if (health.status === 'unhealthy') {
      throw new HttpException(health, HttpStatus.SERVICE_UNAVAILABLE);
    }

    return health;
  }
}
