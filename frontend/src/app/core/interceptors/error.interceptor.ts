import {
  HttpErrorResponse,
  HttpInterceptorFn,
  HttpResponse,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, tap, throwError } from 'rxjs';
import { AuthStore } from '../auth/auth.store';
import { TelemetryEnvelope } from '../models/telemetry.models';
import { extractHttpErrorDetails } from '../telemetry/retry-format.util';
import { TelemetryStatusStore } from '../telemetry/telemetry-status.store';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const telemetryStatus = inject(TelemetryStatusStore);
  const authStore = inject(AuthStore);
  const isApiRequest = req.url.includes('/api/v1/');

  return next(req).pipe(
    tap((event) => {
      if (event instanceof HttpResponse) {
        if (isTelemetryEnvelope(event.body)) {
          telemetryStatus.recordEnvelope(event.body);
        } else if (isApiRequest) {
          telemetryStatus.markLive();
        }
      }
    }),
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse) {
        const parsed = extractHttpErrorDetails(error);

        if (isApiRequest) {
          if (error.status === 0 || error.status === 502 || error.status === 504) {
            telemetryStatus.markOffline();
          } else if (error.status === 503) {
            telemetryStatus.markDegraded(parsed.isRateLimited ? 'rate_limited' : 'degraded');
          } else if (error.status >= 500) {
            telemetryStatus.markDegraded('degraded');
          } else {
            telemetryStatus.markProxyConnected();
          }
        }

        const isAuthMeRequest = req.url.endsWith('/api/v1/auth/me');
        const isAuthSubmitRequest =
          req.url.includes('/api/v1/auth/login') || req.url.includes('/api/v1/auth/register');

        if (error.status === 401 && isAuthMeRequest) {
          authStore.logout();
          return throwError(() => error);
        }

        if (error.status === 401 && !req.url.includes('/api/v1/auth/')) {
          authStore.logout();
        }

        if (!(isAuthSubmitRequest && authStore.authModalOpen())) {
          telemetryStatus.pushToast({
            severity: error.status === 503 || error.status === 0 || error.status === 429 ? 'warning' : 'error',
            title: parsed.title,
            message: parsed.detail,
            retryAfter:
              error.status === 503 || error.status === 429
                ? (parsed.retryAfterFormatted ?? undefined)
                : undefined,
          });
        }
      }

      return throwError(() => error);
    })
  );
};

function isTelemetryEnvelope(body: unknown): body is TelemetryEnvelope<unknown> {
  return (
    typeof body === 'object' &&
    body !== null &&
    'data' in body &&
    'stale' in body &&
    typeof (body as TelemetryEnvelope<unknown>).stale === 'boolean'
  );
}
