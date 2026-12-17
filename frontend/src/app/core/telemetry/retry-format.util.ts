import { HttpErrorResponse } from '@angular/common/http';
import { ProblemDetail } from '../models/telemetry.models';

export interface ParsedHttpError {
  readonly status: number;
  readonly title: string;
  readonly detail: string;
  readonly retryAfterRaw: string | null;
  readonly retryAfterFormatted: string | null;
  readonly isRateLimited: boolean;
}

export function formatRetryDuration(raw: string | number | null | undefined): string | null {
  if (raw === null || raw === undefined) {
    return null;
  }

  let seconds: number | null = null;
  if (typeof raw === 'number') {
    seconds = Number.isFinite(raw) ? raw : null;
  } else {
    const trimmed = raw.trim();
    if (!trimmed) {
      return null;
    }
    if (/^\d+(\.\d+)?$/.test(trimmed)) {
      seconds = Number(trimmed);
    } else {
      const targetMs = Date.parse(trimmed);
      if (!Number.isNaN(targetMs)) {
        seconds = Math.max(0, Math.ceil((targetMs - Date.now()) / 1000));
      }
    }
  }

  if (seconds === null || !Number.isFinite(seconds) || seconds <= 0) {
    return null;
  }

  if (seconds < 60) {
    return `${Math.ceil(seconds)}s`;
  }

  if (seconds < 3600) {
    const wholeSeconds = Math.ceil(seconds);
    const mins = Math.floor(wholeSeconds / 60);
    const remSecs = wholeSeconds % 60;
    return remSecs > 0 ? `${mins}m ${remSecs}s` : `${mins}m`;
  }

  const totalMinutes = Math.round(seconds / 60);
  const hours = Math.floor(totalMinutes / 60);
  const mins = totalMinutes % 60;
  return mins > 0 ? `${hours}h ${mins}m` : `${hours}h`;
}

export function formatUtcTimestamp(iso: string | null | undefined): string {
  if (!iso || !iso.trim()) {
    return '—';
  }
  const parsed = Date.parse(iso);
  if (Number.isNaN(parsed)) {
    return iso.trim();
  }
  const d = new Date(parsed).toISOString();
  return `${d.slice(0, 10)} ${d.slice(11, 16)} UTC`;
}

export function extractHttpErrorDetails(err: unknown): ParsedHttpError {
  if (err instanceof HttpErrorResponse) {
    const problem =
      typeof err.error === 'object' && err.error !== null ? (err.error as ProblemDetail) : null;
    const rawRetry =
      err.headers.get('Retry-After') ??
      (problem?.retryAfter !== undefined && problem.retryAfter !== null
        ? String(problem.retryAfter)
        : null);
    const retryAfterFormatted = formatRetryDuration(rawRetry);

    const fieldErrors = problem?.errors ? Object.values(problem.errors).join(' ') : '';
    const detail =
      err.status === 0
        ? 'Backend API is unreachable. Verify the OrbitalDeck server is running.'
        : fieldErrors ||
          problem?.detail ||
          err.message ||
          'An unexpected telemetry communication error occurred.';

    const title =
      err.status === 0 ? 'API Offline' : (problem?.title ?? `HTTP ${err.status || 'Network'} Error`);

    const isRateLimited =
      Boolean(rawRetry) ||
      title.toLowerCase().includes('rate limit') ||
      detail.toLowerCase().includes('rate limit');

    return {
      status: err.status,
      title,
      detail,
      retryAfterRaw: rawRetry,
      retryAfterFormatted,
      isRateLimited,
    };
  }

  return {
    status: 0,
    title: 'Telemetry Request Failed',
    detail: err instanceof Error ? err.message : 'Unable to reach telemetry service.',
    retryAfterRaw: null,
    retryAfterFormatted: null,
    isRateLimited: false,
  };
}
