import { Injectable, signal } from '@angular/core';
import { TelemetryEnvelope } from '../models/telemetry.models';

export type ToastSeverity = 'info' | 'warning' | 'error';
export type ConnectionStatus = 'connecting' | 'live' | 'stale' | 'offline';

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
  private readonly _isStale = signal(false);
  private readonly _lastSource = signal<string | null>(null);
  private readonly _lastUpdatedAt = signal<string | null>(null);
  private readonly _toasts = signal<HudToast[]>([]);

  private nextToastId = 1;
  private lastStaleToastSource: string | null = null;

  readonly status = this._status.asReadonly();
  readonly isStale = this._isStale.asReadonly();
  readonly lastSource = this._lastSource.asReadonly();
  readonly lastUpdatedAt = this._lastUpdatedAt.asReadonly();
  readonly toasts = this._toasts.asReadonly();

  recordEnvelope<T>(envelope: TelemetryEnvelope<T>): void {
    this._status.set(envelope.stale ? 'stale' : 'live');
    this._isStale.set(envelope.stale);
    this._lastSource.set(envelope.source);
    this._lastUpdatedAt.set(envelope.fetchedAt);

    if (envelope.stale && this.lastStaleToastSource !== envelope.source) {
      this.lastStaleToastSource = envelope.source;
      this.pushToast({
        severity: 'warning',
        title: `Cached Snapshot Active (${envelope.source})`,
        message: 'Live NASA telemetry is temporarily degraded. Serving latest PostgreSQL snapshot.',
      });
    } else if (!envelope.stale) {
      this.lastStaleToastSource = null;
    }
  }

  markLive(): void {
    if (this._status() === 'connecting' || this._status() === 'offline') {
      this._status.set('live');
    }
  }

  markOffline(): void {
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
