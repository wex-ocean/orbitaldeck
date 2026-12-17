import { Injectable, signal } from '@angular/core';
import { TelemetryEnvelope } from '../models/telemetry.models';

export type ToastSeverity = 'info' | 'warning' | 'error';
export type ConnectionStatus =
  | 'connecting'
  | 'live'
  | 'stale'
  | 'rate_limited'
  | 'degraded'
  | 'offline';
export type ProxyStatus = 'checking' | 'connected' | 'offline';

export interface HudToast {
  id: number;
  severity: ToastSeverity;
  title: string;
  message: string;
  retryAfter?: string;
}

@Injectable({ providedIn: 'root' })
export class TelemetryStatusStore {
  private readonly _status = signal<ConnectionStatus>('connecting');
  private readonly _proxyStatus = signal<ProxyStatus>('checking');
  private readonly _isStale = signal(false);
  private readonly _lastSource = signal<string | null>(null);
  private readonly _lastUpdatedAt = signal<string | null>(null);
  private readonly _toasts = signal<HudToast[]>([]);

  private nextToastId = 1;
  private lastStaleToastKey: string | null = null;

  readonly status = this._status.asReadonly();
  readonly proxyStatus = this._proxyStatus.asReadonly();
  readonly isStale = this._isStale.asReadonly();
  readonly lastSource = this._lastSource.asReadonly();
  readonly lastUpdatedAt = this._lastUpdatedAt.asReadonly();
  readonly toasts = this._toasts.asReadonly();

  recordEnvelope<T>(envelope: TelemetryEnvelope<T>): void {
    this._proxyStatus.set('connected');
    this._status.set(envelope.stale ? 'stale' : 'live');
    this._isStale.set(envelope.stale);
    this._lastSource.set(envelope.source);
    this._lastUpdatedAt.set(envelope.fetchedAt);

    const warnings = envelope.warnings ?? [];
    if (envelope.stale) {
      const warningKey = `${envelope.source}:${warnings.join('|')}`;
      if (this.lastStaleToastKey !== warningKey) {
        this.lastStaleToastKey = warningKey;
        this.pushToast({
          severity: 'warning',
          title: warnings.length > 0
            ? `Partial Telemetry (${envelope.source})`
            : `Cached Snapshot Active (${envelope.source})`,
          message:
            warnings.length > 0
              ? warnings.join(' ')
              : 'Live NASA telemetry is temporarily degraded. Serving latest PostgreSQL snapshot.',
        });
      }
    } else {
      this.lastStaleToastKey = null;
    }
  }

  markLive(): void {
    this._proxyStatus.set('connected');
    if (this._status() !== 'stale') {
      this._status.set('live');
    }
  }

  markProxyConnected(): void {
    this._proxyStatus.set('connected');
  }

  markDegraded(kind: 'rate_limited' | 'degraded'): void {
    this._proxyStatus.set('connected');
    this._status.set(kind);
  }

  markOffline(): void {
    this._proxyStatus.set('offline');
    this._status.set('offline');
    this._isStale.set(false);
  }

  pushToast(input: Omit<HudToast, 'id'>): void {
    const id = this.nextToastId++;
    const toast: HudToast = { id, ...input };
    this._toasts.update((items) => [...items.slice(-3), toast]);

    const timeoutMs = input.severity === 'error' ? 12000 : 8000;
    if (typeof window !== 'undefined') {
      window.setTimeout(() => this.dismissToast(id), timeoutMs);
    }
  }

  dismissToast(id: number): void {
    this._toasts.update((items) => items.filter((item) => item.id !== id));
  }
}
