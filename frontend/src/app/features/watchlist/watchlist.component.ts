import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { AuthStore } from '../../core/auth/auth.store';
import { WatchedEventDto, WatchlistAsteroidDto } from '../../core/models/telemetry.models';
import { TelemetryApiService } from '../../core/services/telemetry-api.service';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';

@Component({
  selector: 'app-watchlist',
  imports: [DatePipe, DecimalPipe, RouterLink],
  templateUrl: './watchlist.component.html',
  styleUrl: './watchlist.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WatchlistComponent {
  private readonly telemetryApi = inject(TelemetryApiService);
  private readonly telemetryStatus = inject(TelemetryStatusStore);
  protected readonly authStore = inject(AuthStore);

  protected readonly asteroids = signal<WatchlistAsteroidDto[]>([]);
  protected readonly events = signal<WatchedEventDto[]>([]);
  protected readonly loading = signal(false);
  protected readonly deletingId = signal<string | null>(null);

  constructor() {
    this.loadWatchlists();
  }

  protected loadWatchlists(): void {
    this.loading.set(true);
    forkJoin({
      asteroids: this.telemetryApi.listWatchlistAsteroids(),
      events: this.telemetryApi.listWatchedEvents(),
    }).subscribe({
      next: ({ asteroids, events }) => {
        this.asteroids.set(asteroids);
        this.events.set(events);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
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
}
