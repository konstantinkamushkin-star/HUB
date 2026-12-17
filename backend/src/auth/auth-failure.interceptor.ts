import {
  CallHandler,
  ExecutionContext,
  Injectable,
  NestInterceptor,
} from '@nestjs/common';
import { Observable, throwError } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { AnalyticsEventsService } from '../analytics/analytics-events.service';
import {
  matchAuthFailureAction,
  resolveAuthFailureReason,
} from './auth-failure';

@Injectable()
export class AuthFailureInterceptor implements NestInterceptor {
  constructor(private readonly analytics: AnalyticsEventsService) {}

  intercept(context: ExecutionContext, next: CallHandler): Observable<unknown> {
    if (context.getType() !== 'http') {
      return next.handle();
    }

    const request = context.switchToHttp().getRequest<{
      originalUrl?: string;
      url?: string;
      path?: string;
    }>();
    const action = matchAuthFailureAction(
      request?.originalUrl || request?.url || request?.path,
    );
    if (!action) {
      return next.handle();
    }

    return next.handle().pipe(
      catchError((err: unknown) => {
        this.analytics.recordAuthFailure(
          action,
          resolveAuthFailureReason(err),
        );
        return throwError(() => err);
      }),
    );
  }
}
