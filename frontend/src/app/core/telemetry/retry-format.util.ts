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

export function parseUtcMillis(raw: string | null | undefined): number {
  if (!raw || !raw.trim()) {
    return Number.NaN;
  }
  const trimmed = raw.trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(trimmed)) {
    return Date.parse(`${trimmed}T00:00:00Z`);
  }
  const isoLike = trimmed.replace(/^(\d{4}-\d{2}-\d{2})\s+/, '$1T');
  if (/^\d{4}-\d{2}-\d{2}T/.test(isoLike) && !/(?:[zZ]|[+-]\d{2}:?\d{2})$/.test(isoLike)) {
    return Date.parse(`${isoLike}Z`);
  }
  return Date.parse(isoLike);
}

export function formatUtcTimestamp(iso: string | null | undefined): string {
  if (!iso || !iso.trim()) {
    return '—';
  }
  const parsed = parseUtcMillis(iso);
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
    const headerOrProblemRetry =
      err.headers.get('Retry-After') ??
      (problem?.retryAfter !== undefined && problem.retryAfter !== null
        ? String(problem.retryAfter)
        : null);

    const fieldErrors = problem?.errors ? Object.values(problem.errors).join(' ') : '';
    const rawDetail =
      err.status === 0
        ? 'Backend API is unreachable. Verify the OrbitalDeck server is running.'
        : fieldErrors ||
          problem?.detail ||
          err.message ||
          'An unexpected telemetry communication error occurred.';

    const title =
      err.status === 0 ? 'API Offline' : (problem?.title ?? `HTTP ${err.status || 'Network'} Error`);

    const embeddedSecondsMatch = /\b(\d+)\s*(?:seconds?|s)\b/i.exec(rawDetail);
    const effectiveRawRetry = headerOrProblemRetry ?? embeddedSecondsMatch?.[1] ?? null;
    const retryAfterFormatted = formatRetryDuration(effectiveRawRetry);

    const isAuthRateLimited =
      err.status === 429 &&
      (Boolean(problem?.type?.includes('auth-rate-limited')) ||
        /authentication/i.test(title) ||
        /authentication/i.test(rawDetail));

    const isRateLimited =
      !isAuthRateLimited &&
      (err.status === 429 ||
        (err.status === 503 &&
          (Boolean(effectiveRawRetry) ||
            /rate limit|quota/i.test(title) ||
            /rate limit|quota/i.test(rawDetail))));

    let detail = rawDetail;
    if (isAuthRateLimited) {
      detail = retryAfterFormatted
        ? `Too many authentication attempts. Try again in ${retryAfterFormatted}.`
        : rawDetail;
    } else if (isRateLimited) {
      const providerPrefix = rawDetail.trim().toUpperCase().startsWith('EONET') ? 'EONET' : 'NASA';
      detail = retryAfterFormatted
        ? `${providerPrefix} API quota reached. Try again in ${retryAfterFormatted}.`
        : `${providerPrefix} API quota reached. Please try again later.`;
    } else if (retryAfterFormatted && embeddedSecondsMatch) {
      detail = rawDetail.replace(/\b\d+\s*(?:seconds?|s)\b/i, retryAfterFormatted);
    }

    return {
      status: err.status,
      title,
      detail,
      retryAfterRaw: effectiveRawRetry,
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
