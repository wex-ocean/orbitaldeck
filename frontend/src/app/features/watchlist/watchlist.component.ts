import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { AuthStore } from '../../core/auth/auth.store';
import {
  AlertType,
  WatchedEventDto,
  WatchlistAlertDto,
  WatchlistAsteroidDto,
} from '../../core/models/telemetry.models';
import { TelemetryApiService } from '../../core/services/telemetry-api.service';
import { formatUtcTimestamp } from '../../core/telemetry/retry-format.util';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';
import { WatchlistAlertsStore } from '../../core/telemetry/watchlist-alerts.store';

@Component({
  selector: 'app-watchlist',
  imports: [DatePipe, DecimalPipe, FormsModule, RouterLink],
  templateUrl: './watchlist.component.html',
  styleUrl: './watchlist.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WatchlistComponent {
  private readonly telemetryApi = inject(TelemetryApiService);
  private readonly telemetryStatus = inject(TelemetryStatusStore);
  private readonly alertsStore = inject(WatchlistAlertsStore);
  protected readonly authStore = inject(AuthStore);

  protected readonly asteroids = signal<WatchlistAsteroidDto[]>([]);
  protected readonly events = signal<WatchedEventDto[]>([]);
  protected readonly alerts = signal<WatchlistAlertDto[]>([]);
  protected readonly unacknowledgedOnly = signal(false);
  protected readonly unacknowledgedCount = this.alertsStore.unacknowledgedCount;

  protected readonly loading = signal(false);
  protected readonly alertsLoading = signal(false);
  protected readonly deletingId = signal<string | null>(null);

  protected readonly editingAsteroidId = signal<string | null>(null);
  protected readonly editThreshold = signal<number>(1);
  protected readonly editNotifyHazardous = signal<boolean>(true);
  protected readonly editValidationError = signal<string | null>(null);
  protected readonly savingAsteroidId = signal<string | null>(null);

  protected readonly acknowledgingId = signal<string | null>(null);
  protected readonly acknowledgingAll = signal(false);
  protected readonly deletingAlertId = signal<string | null>(null);

  constructor() {
    this.loadWatchlists();
  }

  protected loadWatchlists(): void {
    this.loading.set(true);
    this.alertsLoading.set(true);
    forkJoin({
      asteroids: this.telemetryApi.listWatchlistAsteroids(),
      events: this.telemetryApi.listWatchedEvents(),
      inbox: this.telemetryApi.getWatchlistAlerts(this.unacknowledgedOnly()),
    }).subscribe({
      next: ({ asteroids, events, inbox }) => {
        this.asteroids.set(asteroids);
        this.events.set(events);
        this.alerts.set(inbox.alerts);
        this.alertsStore.setUnreadCount(inbox.unacknowledgedCount);
        this.loading.set(false);
        this.alertsLoading.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.alertsLoading.set(false);
      },
    });
  }

  protected toggleUnacknowledgedOnly(checked: boolean): void {
    this.unacknowledgedOnly.set(checked);
    this.loadAlerts();
  }

  protected loadAlerts(): void {
    this.alertsLoading.set(true);
    this.telemetryApi.getWatchlistAlerts(this.unacknowledgedOnly()).subscribe({
      next: (inbox) => {
        this.alerts.set(inbox.alerts);
        this.alertsStore.setUnreadCount(inbox.unacknowledgedCount);
        this.alertsLoading.set(false);
      },
      error: () => {
        this.alertsLoading.set(false);
      },
    });
  }

  protected startEditAsteroid(item: WatchlistAsteroidDto): void {
    this.editingAsteroidId.set(item.id);
    this.editThreshold.set(item.alertThresholdLunarDist);
    this.editNotifyHazardous.set(item.notifyOnHazardous);
    this.editValidationError.set(null);
  }

  protected cancelEditAsteroid(): void {
    this.editingAsteroidId.set(null);
    this.editValidationError.set(null);
  }

  protected onEditThresholdChange(value: number | string | null): void {
    const parsed = typeof value === 'number' ? value : Number(value);
    this.editThreshold.set(parsed);
    if (this.editValidationError()) {
      this.editValidationError.set(null);
    }
  }

  protected saveAsteroidEdit(item: WatchlistAsteroidDto): void {
    if (this.savingAsteroidId()) {
      return;
    }

    const threshold = this.editThreshold();
    if (!Number.isFinite(threshold) || threshold <= 0) {
      this.editValidationError.set('Alert threshold must be greater than 0 LD.');
      return;
    }

    this.savingAsteroidId.set(item.id);
    this.editValidationError.set(null);
    this.telemetryApi
      .updateWatchlistAsteroid(item.id, {
        alertThresholdLunarDist: threshold,
        notifyOnHazardous: this.editNotifyHazardous(),
      })
      .subscribe({
        next: (updated) => {
          this.asteroids.update((items) =>
            items.map((entry) => (entry.id === updated.id ? updated : entry))
          );
          this.savingAsteroidId.set(null);
          this.editingAsteroidId.set(null);
          this.telemetryStatus.pushToast({
            severity: 'info',
            title: 'Watchlist Updated',
            message: `${updated.asteroidName} alert threshold set to ${updated.alertThresholdLunarDist} LD.`,
          });
        },
        error: () => {
          this.savingAsteroidId.set(null);
        },
      });
  }

  protected deleteAsteroid(item: WatchlistAsteroidDto): void {
    if (this.deletingId()) {
      return;
    }
    this.deletingId.set(item.id);
    this.telemetryApi.deleteWatchlistAsteroid(item.id).subscribe({
      next: () => {
        this.asteroids.update((items) => items.filter((entry) => entry.id !== item.id));
        if (this.editingAsteroidId() === item.id) {
          this.cancelEditAsteroid();
        }
        this.deletingId.set(null);
        this.telemetryStatus.pushToast({
          severity: 'info',
          title: 'Asteroid Removed',
          message: `${item.asteroidName} removed from your watchlist.`,
        });
      },
      error: () => {
        this.deletingId.set(null);
      },
    });
  }

  protected deleteEvent(item: WatchedEventDto): void {
    if (this.deletingId()) {
      return;
    }
    this.deletingId.set(item.id);
    this.telemetryApi.deleteWatchedEvent(item.id).subscribe({
      next: () => {
        this.events.update((items) => items.filter((entry) => entry.id !== item.id));
        this.deletingId.set(null);
        this.telemetryStatus.pushToast({
          severity: 'info',
          title: 'Event Unwatched',
          message: `${item.title} removed from your watched hazards.`,
        });
      },
      error: () => {
        this.deletingId.set(null);
      },
    });
  }

  protected acknowledgeAlert(alert: WatchlistAlertDto): void {
    if (alert.acknowledged || this.acknowledgingId()) {
      return;
    }
    this.acknowledgingId.set(alert.id);
    this.telemetryApi.acknowledgeAlert(alert.id).subscribe({
      next: (updated) => {
        this.alerts.update((items) =>
          this.unacknowledgedOnly()
            ? items.filter((entry) => entry.id !== updated.id)
            : items.map((entry) => (entry.id === updated.id ? updated : entry))
        );
        this.alertsStore.decrementUnread(1);
        this.acknowledgingId.set(null);
      },
      error: () => {
        this.acknowledgingId.set(null);
      },
    });
  }

  protected acknowledgeAllAlerts(): void {
    if (this.unacknowledgedCount() === 0 || this.acknowledgingAll()) {
      return;
    }
    this.acknowledgingAll.set(true);
    this.telemetryApi.acknowledgeAllAlerts().subscribe({
      next: (response) => {
        this.alerts.update((items) =>
          this.unacknowledgedOnly()
            ? []
            : items.map((entry) => ({ ...entry, acknowledged: true }))
        );
        this.alertsStore.setUnreadCount(0);
        this.acknowledgingAll.set(false);
        this.telemetryStatus.pushToast({
          severity: 'info',
          title: 'Alerts Acknowledged',
          message: `Marked ${response.updatedCount} alert${response.updatedCount === 1 ? '' : 's'} as read.`,
        });
      },
      error: () => {
        this.acknowledgingAll.set(false);
      },
    });
  }

  protected deleteAlert(alert: WatchlistAlertDto): void {
    if (this.deletingAlertId()) {
      return;
    }
    this.deletingAlertId.set(alert.id);
    this.telemetryApi.deleteAlert(alert.id).subscribe({
      next: () => {
        this.alerts.update((items) => items.filter((entry) => entry.id !== alert.id));
        if (!alert.acknowledged) {
          this.alertsStore.decrementUnread(1);
        }
        this.deletingAlertId.set(null);
      },
      error: () => {
        this.deletingAlertId.set(null);
      },
    });
  }

  protected formatAlertType(type: AlertType): string {
    switch (type) {
      case 'ASTEROID_PROXIMITY':
        return 'Close Approach';
      case 'ASTEROID_HAZARDOUS':
        return 'Hazardous NEO';
      case 'EONET_STATUS_CHANGE':
        return 'Hazard Status';
    }
  }

  protected formatTimestamp(iso: string): string {
    return formatUtcTimestamp(iso);
  }
}
