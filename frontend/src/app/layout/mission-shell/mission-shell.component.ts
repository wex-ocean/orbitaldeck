import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthStore } from '../../core/auth/auth.store';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';
import { AuthModalComponent } from '../auth-modal/auth-modal.component';

interface NavRouteItem {
  path: string;
  label: string;
  subsystem: string;
  badge: string;
}

@Component({
  selector: 'app-mission-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, AuthModalComponent],
  templateUrl: './mission-shell.component.html',
  styleUrl: './mission-shell.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MissionShellComponent {
  protected readonly authStore = inject(AuthStore);
  protected readonly telemetryStatus = inject(TelemetryStatusStore);

  protected readonly mobileNavOpen = signal(false);
  protected readonly utcClock = signal(formatUtcClock(new Date()));

  protected readonly navItems: readonly NavRouteItem[] = [
    { path: '/asteroids', label: 'Asteroids', subsystem: 'NeoWs Radar', badge: 'NEO' },
    { path: '/space-weather', label: 'Space Weather', subsystem: 'DONKI Solar', badge: 'SWX' },
    { path: '/earth-events', label: 'Earth Hazards', subsystem: 'EONET v3 Geo', badge: 'GEO' },
    { path: '/apod-mars', label: 'Cosmic Imagery', subsystem: 'APOD & EPIC', badge: 'IMG' },
    { path: '/watchlist', label: 'Watchlist & Alerts', subsystem: 'Operator Ops', badge: 'OPS' },
  ];

  constructor() {
    const destroyRef = inject(DestroyRef);
    if (typeof window !== 'undefined') {
      const intervalId = window.setInterval(() => {
        this.utcClock.set(formatUtcClock(new Date()));
      }, 1000);
      destroyRef.onDestroy(() => window.clearInterval(intervalId));
    }
  }

  protected toggleMobileNav(): void {
    this.mobileNavOpen.update((open) => !open);
  }

  protected closeMobileNav(): void {
    this.mobileNavOpen.set(false);
  }
}

function formatUtcClock(date: Date): string {
  const iso = date.toISOString();
  return `${iso.slice(0, 10)} ${iso.slice(11, 19)} UTC`;
}
