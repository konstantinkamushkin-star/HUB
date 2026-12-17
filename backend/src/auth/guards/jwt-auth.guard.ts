import {
  ExecutionContext,
  ForbiddenException,
  Injectable,
} from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { AuthGuard } from '@nestjs/passport';
import { IS_PUBLIC_KEY } from '../decorators/public.decorator';

/**
 * Routes a partner may call while `mustChangePassword` is still true
 * (temporary password from welcome email). Everything else → 403.
 */
function isAllowedWhileMustChangePassword(
  method: string,
  path: string,
): boolean {
  const m = method.toUpperCase();
  const p = path.split('?')[0].replace(/\/+$/, '').toLowerCase();
  if (m === 'GET' && p.endsWith('/auth/me')) {
    return true;
  }
  if (m === 'PATCH' && p.endsWith('/auth/password')) {
    return true;
  }
  return false;
}

@Injectable()
export class JwtAuthGuard extends AuthGuard('jwt') {
  constructor(private reflector: Reflector) {
    super();
  }

  canActivate(context: ExecutionContext) {
    const isPublic = this.reflector.getAllAndOverride<boolean>(IS_PUBLIC_KEY, [
      context.getHandler(),
      context.getClass(),
    ]);
    if (isPublic) {
      return true;
    }
    return super.canActivate(context);
  }

  handleRequest<TUser = { mustChangePassword?: boolean }>(
    err: unknown,
    user: TUser,
    info: unknown,
    context: ExecutionContext,
    status?: unknown,
  ): TUser {
    const resolved = super.handleRequest(err, user, info, context, status) as {
      mustChangePassword?: boolean;
    } & TUser;

    if (resolved?.mustChangePassword === true) {
      const req = context.switchToHttp().getRequest<{
        method?: string;
        originalUrl?: string;
        url?: string;
        path?: string;
      }>();
      const method = req?.method ?? 'GET';
      const path = req?.originalUrl || req?.url || req?.path || '';
      if (!isAllowedWhileMustChangePassword(method, path)) {
        throw new ForbiddenException({
          message:
            'Password change required before using the API. Call PATCH /auth/password.',
          reason: 'must_change_password',
        });
      }
    }

    return resolved;
  }
}
