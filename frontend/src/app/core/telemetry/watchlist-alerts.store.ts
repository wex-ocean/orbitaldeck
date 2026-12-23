import { Injectable, inject, signal } from '@angular/core';
import { AuthStore } from '../auth/auth.store';
import { TelemetryApiService } from '../services/telemetry-api.service';

@Injectable({ providedIn: 'root' })
export class WatchlistAlertsStore {
  private readonly telemetryApi = inject(TelemetryApiService);
  private readonly authStore = inject(AuthStore);

  private readonly _unacknowledgedCount = signal(0);
  readonly unacknowledgedCount = this._unacknowledgedCount.asReadonly();

  refreshUnreadCount(): void {
    if (!this.authStore.isAuthenticated()) {
      this._unacknowledgedCount.set(0);
      return;
    }

    this.telemetryApi.getWatchlistAlerts(true).subscribe({
      next: (inbox) => {
        this._unacknowledgedCount.set(Math.max(0, inbox.unacknowledgedCount));
      },
      error: () => {
        // Keep current count on transient failures.
      },
    });
  }

  setUnreadCount(count: number): void {
    this._unacknowledgedCount.set(Math.max(0, count));
  }

  decrementUnread(delta = 1): void {
    this._unacknowledgedCount.update((current) => Math.max(0, current - delta));
  }

  clear(): void {
    this._unacknowledgedCount.set(0);
  }
}
