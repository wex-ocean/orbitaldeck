import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import {
  extractHttpErrorDetails,
  formatRetryDuration,
  formatUtcTimestamp,
  parseUtcMillis,
} from './retry-format.util';

describe('retry-format.util', () => {
  it('parses timezone-less NASA EPIC timestamps as UTC without local-offset shift', () => {
    expect(formatUtcTimestamp('2026-12-19 00:45:55')).toBe('2026-12-19 00:45 UTC');
    expect(parseUtcMillis('2026-12-19 00:45:55')).toBe(Date.UTC(2026, 11, 19, 0, 45, 55));
  });

  it('preserves explicit Z and offset timestamps converted to UTC', () => {
    expect(formatUtcTimestamp('2026-12-17T05:12Z')).toBe('2026-12-17 05:12 UTC');
    expect(formatUtcTimestamp('2026-12-19T06:30:55+05:45')).toBe('2026-12-19 00:45 UTC');
    expect(formatUtcTimestamp('2026-12-19')).toBe('2026-12-19 00:00 UTC');
  });

  it('formats retry durations into human-readable units', () => {
    expect(formatRetryDuration(18060)).toBe('5h 1m');
    expect(formatRetryDuration(60)).toBe('1m');
    expect(formatRetryDuration(42)).toBe('42s');
  });

  it('formats auth 429 rate-limit responses without rewriting them as NASA quota errors', () => {
    const error = new HttpErrorResponse({
      status: 429,
      headers: new HttpHeaders({ 'Retry-After': '60' }),
      error: {
        type: 'urn:orbitaldeck:problem:auth-rate-limited',
        title: 'Too Many Authentication Attempts',
        status: 429,
        detail: 'Too many authentication attempts. Try again in 60s.',
        retryAfter: 60,
      },
    });

    const parsed = extractHttpErrorDetails(error);
    expect(parsed.detail).toBe('Too many authentication attempts. Try again in 1m.');
    expect(parsed.retryAfterFormatted).toBe('1m');
    expect(parsed.isRateLimited).toBe(false);
  });
});
