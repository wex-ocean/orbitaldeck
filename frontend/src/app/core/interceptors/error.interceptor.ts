import {
  HttpErrorResponse,
  HttpInterceptorFn,
  HttpResponse,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, tap, throwError } from 'rxjs';
import { AuthStore } from '../auth/auth.store';
import { ProblemDetail, TelemetryEnvelope } from '../models/telemetry.models';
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
        const problem = extractProblemDetail(error);
        const retryAfter =
          error.headers.get('Retry-After') ??
          (problem?.retryAfter !== undefined ? String(problem.retryAfter) : undefined);

        if (isApiRequest && (error.status === 0 || error.status >= 500)) {
          telemetryStatus.markOffline();
        }

        if (error.status === 401 && !req.url.includes('/api/v1/auth/')) {
          authStore.logout();
        }

        const fieldMessage = problem?.errors
          ? Object.values(problem.errors).join(' ')
          : undefined;
        const message =
          error.status === 0
            ? 'Backend API is unreachable. Verify the OrbitalDeck server is running.'
            : fieldMessage ||
              problem?.detail ||
              error.message ||
              'An unexpected telemetry communication error occurred.';

        telemetryStatus.pushToast({
          severity: error.status === 503 || error.status === 0 ? 'warning' : 'error',
          title:
            error.status === 0
              ? 'API Offline'
              : problem?.title ?? `HTTP ${error.status || 'Network'} Error`,
          message,
          retryAfter: error.status === 503 ? retryAfter : undefined,
        });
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

function extractProblemDetail(error: HttpErrorResponse): ProblemDetail | null {
  if (typeof error.error === 'object' && error.error !== null) {
    return error.error as ProblemDetail;
  }
  return null;
}
