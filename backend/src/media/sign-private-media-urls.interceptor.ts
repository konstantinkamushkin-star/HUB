import {
  CallHandler,
  ExecutionContext,
  Injectable,
  NestInterceptor,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { signPrivateMediaInPayload } from './sign-private-media-payload.util';

/**
 * Global safety net: re-sign private and public media URL strings in JSON
 * responses so forgotten serializers (avatarUrl / photoURL / cardImageUrl /
 * photos[]) do not leak unsigned or expired `/api/media/private/` paths, and
 * feed `/api/media/files/…` paths get longer-lived signatures for Coil.
 */
@Injectable()
export class SignPrivateMediaUrlsInterceptor implements NestInterceptor {
  constructor(private readonly configService: ConfigService) {}

  intercept(_context: ExecutionContext, next: CallHandler): Observable<unknown> {
    const secret = resolveJwtSecret(this.configService);
    return next.handle().pipe(
      map((data) => signPrivateMediaInPayload(data, secret)),
    );
  }
}
