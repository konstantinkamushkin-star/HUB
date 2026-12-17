import { CACHE_MANAGER } from '@nestjs/cache-manager';
import { Inject, Injectable, Logger } from '@nestjs/common';
import type { Cache } from 'cache-manager';
import { DataSource } from 'typeorm';

/** Access JWT lifetime used when minting tokens (keep in sync with AuthService). */
export const ACCESS_TOKEN_TTL = '15m';
export const ACCESS_TOKEN_TTL_MS = 15 * 60 * 1000;

/**
 * Revokes access JWTs after logout (and all-sessions wipes) via cache denylist /
 * per-user revoke epoch, with Postgres as durable backup.
 * Refresh tokens remain the source of truth in Postgres; access tokens are
 * short-lived and checked here on every request.
 *
 * Cache/DB read failures fail closed (treat as revoked) so a down Redis or
 * Postgres blip cannot resurrect logged-out sessions on any environment.
 */
@Injectable()
export class AccessTokenRevokeService {
  private static readonly JTI_PREFIX = 'auth:access:deny:';
  private static readonly USER_EPOCH_PREFIX = 'auth:access:user-epoch:';

  private readonly logger = new Logger(AccessTokenRevokeService.name);

  constructor(
    @Inject(CACHE_MANAGER) private readonly cache: Cache,
    private readonly dataSource: DataSource,
  ) {}

  /** Denylist a single access jti until max(remaining TTL, token life). */
  async denyAccessJti(jti: string, ttlMs = ACCESS_TOKEN_TTL_MS): Promise<void> {
    const id = jti?.trim();
    if (!id || ttlMs <= 0) return;
    const ttl = Math.max(1_000, Math.ceil(ttlMs));
    await this.cacheSetSafe(
      `${AccessTokenRevokeService.JTI_PREFIX}${id}`,
      '1',
      ttl,
    );
    try {
      await this.dataSource.query(
        `
        INSERT INTO access_token_denylist (jti, expires_at)
        VALUES ($1, NOW() + make_interval(secs => $2::int))
        ON CONFLICT (jti) DO UPDATE
          SET expires_at = GREATEST(
            access_token_denylist.expires_at,
            EXCLUDED.expires_at
          )
        `,
        [id, Math.ceil(ttl / 1000)],
      );
    } catch (err: unknown) {
      this.logger.warn(
        `access denylist DB write failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
    }
  }

  /**
   * Invalidate every access token with `iat` strictly before this unix second
   * (used on allSessions logout / password wipe). Stored as seconds so a
   * re-login in the same second is not rejected.
   */
  async setUserRevokeEpoch(
    userId: string,
    epochSec = Math.floor(Date.now() / 1000),
    ttlMs = ACCESS_TOKEN_TTL_MS + 60_000,
  ): Promise<void> {
    const id = userId?.trim();
    if (!id) return;
    const ttl = Math.max(1_000, Math.ceil(ttlMs));
    await this.cacheSetSafe(
      `${AccessTokenRevokeService.USER_EPOCH_PREFIX}${id}`,
      epochSec,
      ttl,
    );
    try {
      await this.dataSource.query(
        `
        INSERT INTO access_user_revoke_epoch (user_id, epoch_sec, expires_at)
        VALUES ($1::uuid, $2, NOW() + make_interval(secs => $3::int))
        ON CONFLICT (user_id) DO UPDATE
          SET epoch_sec = GREATEST(
                access_user_revoke_epoch.epoch_sec,
                EXCLUDED.epoch_sec
              ),
              expires_at = GREATEST(
                access_user_revoke_epoch.expires_at,
                EXCLUDED.expires_at
              )
        `,
        [id, epochSec, Math.ceil(ttl / 1000)],
      );
    } catch (err: unknown) {
      this.logger.warn(
        `access user-epoch DB write failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
    }
  }

  async isAccessRevoked(opts: {
    userId: string;
    jti?: string;
    /** JWT `iat` (seconds since epoch). */
    iat?: number;
  }): Promise<boolean> {
    const userId = opts.userId?.trim();
    if (!userId) return true;

    const jti = opts.jti?.trim();
    if (jti) {
      const cacheHit = await this.cacheGetSafe(
        `${AccessTokenRevokeService.JTI_PREFIX}${jti}`,
      );
      if (cacheHit != null && cacheHit !== 'unavailable') {
        return true;
      }
      // Cache miss or Redis down — consult durable denylist.
      const dbDenied = await this.dbJtiDenied(jti);
      if (dbDenied === true) return true;
      // Redis/DB outage must not resurrect a revoked access JWT (prod and
      // multi-pod staging). Prefer a brief 401 over a live logged-out session.
      if (dbDenied === 'error' || cacheHit === 'unavailable') {
        return true;
      }
    }

    const epochCache = await this.cacheGetSafe<number>(
      `${AccessTokenRevokeService.USER_EPOCH_PREFIX}${userId}`,
    );
    let epoch: number | null = null;
    if (typeof epochCache === 'number' && Number.isFinite(epochCache)) {
      epoch = epochCache;
    } else {
      const dbEpoch = await this.dbUserEpoch(userId);
      if (dbEpoch === 'error' || epochCache === 'unavailable') {
        return true;
      }
      if (typeof dbEpoch === 'number') epoch = dbEpoch;
    }

    if (
      typeof epoch === 'number' &&
      Number.isFinite(epoch) &&
      typeof opts.iat === 'number' &&
      Number.isFinite(opts.iat) &&
      opts.iat < epoch
    ) {
      return true;
    }
    return false;
  }

  private async cacheSetSafe(
    key: string,
    value: unknown,
    ttlMs: number,
  ): Promise<void> {
    try {
      await this.cache.set(key, value, ttlMs);
    } catch (err: unknown) {
      this.logger.warn(
        `access revoke cache set failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
    }
  }

  /** `null` miss, value hit, or `'unavailable'` when Redis/cache throws. */
  private async cacheGetSafe<T = unknown>(
    key: string,
  ): Promise<T | null | 'unavailable'> {
    try {
      const hit = await this.cache.get<T>(key);
      return hit == null ? null : hit;
    } catch (err: unknown) {
      this.logger.warn(
        `access revoke cache get failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      return 'unavailable';
    }
  }

  private async dbJtiDenied(
    jti: string,
  ): Promise<boolean | 'error'> {
    try {
      const rows = await this.dataSource.query(
        `
        SELECT 1 FROM access_token_denylist
        WHERE jti = $1 AND expires_at > NOW()
        LIMIT 1
        `,
        [jti],
      );
      return rows.length > 0;
    } catch (err: unknown) {
      this.logger.warn(
        `access denylist DB read failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      return 'error';
    }
  }

  private async dbUserEpoch(
    userId: string,
  ): Promise<number | null | 'error'> {
    try {
      const rows = await this.dataSource.query(
        `
        SELECT epoch_sec FROM access_user_revoke_epoch
        WHERE user_id = $1::uuid AND expires_at > NOW()
        LIMIT 1
        `,
        [userId],
      );
      if (!rows.length) return null;
      const n = Number(rows[0].epoch_sec);
      return Number.isFinite(n) ? n : null;
    } catch (err: unknown) {
      this.logger.warn(
        `access user-epoch DB read failed: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      return 'error';
    }
  }
}
