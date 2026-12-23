import {
  afterRenderEffect,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { AuthStore } from '../../core/auth/auth.store';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';
import { WatchlistAlertsStore } from '../../core/telemetry/watchlist-alerts.store';
import { AuthModalComponent } from '../auth-modal/auth-modal.component';

interface NavRouteItem {
  path: string;
  label: string;
  subsystem: string;
  badge: string;
}

interface CosmicParticle {
  readonly id: number;
  readonly left: number;
  readonly top: number;
  readonly size: number;
  readonly variant: 'blue' | 'purple';
  readonly color: string;
  readonly peakOpacity: number;
  readonly durationSec: number;
  readonly delaySec: number;
  readonly driftX: number;
  readonly driftY: number;
}

const COSMIC_PARTICLES: readonly CosmicParticle[] = [
  // Asteroid belt annulus around (56%, 48%) — 12 particles
  { id: 1, left: 32, top: 34, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.92, durationSec: 9.2, delaySec: -2.4, driftX: 11, driftY: -8 },
  { id: 2, left: 39, top: 21, size: 2, variant: 'purple', color: '#7C3AED', peakOpacity: 0.44, durationSec: 12.6, delaySec: -7.1, driftX: 13, driftY: -5 },
  { id: 3, left: 53, top: 15, size: 3, variant: 'blue', color: '#60A5FA', peakOpacity: 0.94, durationSec: 10.4, delaySec: -5.3, driftX: 14, driftY: 2 },
  { id: 4, left: 68, top: 19, size: 2, variant: 'purple', color: '#9333EA', peakOpacity: 0.38, durationSec: 14.2, delaySec: -11.4, driftX: 10, driftY: 9 },
  { id: 5, left: 79, top: 33, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.9, durationSec: 8.6, delaySec: -3.9, driftX: 7, driftY: 13 },
  { id: 6, left: 82, top: 49, size: 2, variant: 'purple', color: '#6D28D9', peakOpacity: 0.48, durationSec: 13.4, delaySec: -8.2, driftX: -4, driftY: 12 },
  { id: 7, left: 77, top: 66, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.95, durationSec: 11.1, delaySec: -6.5, driftX: -10, driftY: 9 },
  { id: 8, left: 66, top: 79, size: 2, variant: 'purple', color: '#7C3AED', peakOpacity: 0.35, durationSec: 15.0, delaySec: -12.7, driftX: -12, driftY: 4 },
  { id: 9, left: 51, top: 82, size: 3, variant: 'blue', color: '#60A5FA', peakOpacity: 0.89, durationSec: 9.8, delaySec: -1.8, driftX: -14, driftY: -3 },
  { id: 10, left: 37, top: 74, size: 2, variant: 'purple', color: '#9333EA', peakOpacity: 0.42, durationSec: 11.9, delaySec: -9.5, driftX: -9, driftY: -10 },
  { id: 11, left: 30, top: 58, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.91, durationSec: 8.1, delaySec: -4.2, driftX: -3, driftY: -12 },
  { id: 12, left: 45, top: 80, size: 1.5, variant: 'purple', color: '#6D28D9', peakOpacity: 0.52, durationSec: 14.6, delaySec: -13.1, driftX: -11, driftY: -6 },

  // Outer orbital arcs (upper/lower & flanking sweeps) — 10 particles
  { id: 13, left: 22, top: 18, size: 2.5, variant: 'blue', color: '#60A5FA', peakOpacity: 0.9, durationSec: 10.8, delaySec: -4.6, driftX: 12, driftY: -7 },
  { id: 14, left: 29, top: 10, size: 2, variant: 'purple', color: '#7C3AED', peakOpacity: 0.36, durationSec: 15.4, delaySec: -10.3, driftX: 15, driftY: -4 },
  { id: 15, left: 74, top: 10, size: 3, variant: 'blue', color: '#38BDF8', peakOpacity: 0.94, durationSec: 9.5, delaySec: -2.9, driftX: 11, driftY: 8 },
  { id: 16, left: 88, top: 24, size: 2, variant: 'purple', color: '#9333EA', peakOpacity: 0.46, durationSec: 13.8, delaySec: -7.7, driftX: 6, driftY: 14 },
  { id: 17, left: 91, top: 56, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.92, durationSec: 11.4, delaySec: -5.8, driftX: -5, driftY: 13 },
  { id: 18, left: 84, top: 81, size: 2.5, variant: 'purple', color: '#6D28D9', peakOpacity: 0.4, durationSec: 15.8, delaySec: -14.2, driftX: -12, driftY: 7 },
  { id: 19, left: 76, top: 90, size: 2.5, variant: 'blue', color: '#60A5FA', peakOpacity: 0.88, durationSec: 10.1, delaySec: -3.1, driftX: -16, driftY: 3 },
  { id: 20, left: 24, top: 84, size: 2, variant: 'purple', color: '#7C3AED', peakOpacity: 0.5, durationSec: 12.2, delaySec: -8.9, driftX: -10, driftY: -11 },
  { id: 21, left: 19, top: 68, size: 2, variant: 'blue', color: '#38BDF8', peakOpacity: 0.93, durationSec: 8.9, delaySec: -6.1, driftX: -4, driftY: -14 },
  { id: 22, left: 34, top: 92, size: 2, variant: 'purple', color: '#9333EA', peakOpacity: 0.32, durationSec: 14.9, delaySec: -11.9, driftX: -13, driftY: -5 },

  // Deep-space perimeter zones — 10 particles
  { id: 23, left: 6, top: 12, size: 2, variant: 'blue', color: '#38BDF8', peakOpacity: 0.89, durationSec: 12.4, delaySec: -1.4, driftX: 9, driftY: -6 },
  { id: 24, left: 12, top: 28, size: 1.5, variant: 'purple', color: '#6D28D9', peakOpacity: 0.45, durationSec: 15.6, delaySec: -9.8, driftX: 8, driftY: -9 },
  { id: 25, left: 8, top: 76, size: 2.5, variant: 'blue', color: '#60A5FA', peakOpacity: 0.91, durationSec: 7.8, delaySec: -3.6, driftX: -7, driftY: -11 },
  { id: 26, left: 14, top: 91, size: 2, variant: 'purple', color: '#7C3AED', peakOpacity: 0.34, durationSec: 13.1, delaySec: -10.7, driftX: -10, driftY: -8 },
  { id: 27, left: 95, top: 9, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.95, durationSec: 9.0, delaySec: -4.9, driftX: 8, driftY: 9 },
  { id: 28, left: 96, top: 38, size: 2, variant: 'purple', color: '#9333EA', peakOpacity: 0.54, durationSec: 11.7, delaySec: -6.8, driftX: 3, driftY: 13 },
  { id: 29, left: 94, top: 74, size: 2, variant: 'blue', color: '#60A5FA', peakOpacity: 0.88, durationSec: 10.6, delaySec: -2.2, driftX: -8, driftY: 11 },
  { id: 30, left: 92, top: 93, size: 2, variant: 'purple', color: '#6D28D9', peakOpacity: 0.41, durationSec: 16.0, delaySec: -14.8, driftX: -12, driftY: 6 },
  { id: 31, left: 48, top: 6, size: 2, variant: 'blue', color: '#38BDF8', peakOpacity: 0.92, durationSec: 7.4, delaySec: -1.1, driftX: 17, driftY: 1 },
  { id: 32, left: 61, top: 94, size: 2.5, variant: 'blue', color: '#38BDF8', peakOpacity: 0.9, durationSec: 13.9, delaySec: -7.4, driftX: -18, driftY: -2 },
];

@Component({
  selector: 'app-mission-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, AuthModalComponent],
  templateUrl: './mission-shell.component.html',
  styleUrl: './mission-shell.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MissionShellComponent {
  private readonly router = inject(Router);
  protected readonly authStore = inject(AuthStore);
  protected readonly telemetryStatus = inject(TelemetryStatusStore);
  protected readonly alertsStore = inject(WatchlistAlertsStore);

  private readonly routeStage = viewChild<ElementRef<HTMLDivElement>>('routeStage');
  private readonly railLinks = viewChildren<ElementRef<HTMLAnchorElement>>('railLink');

  private activeRouteAnim: Animation | null = null;

  protected readonly mobileNavOpen = signal(false);
  protected readonly utcClock = signal(formatUtcClock(new Date()));
  protected readonly activePath = signal(normalizePath(this.router.url));

  protected readonly indicatorTop = signal(0);
  protected readonly indicatorHeight = signal(0);
  protected readonly indicatorVisible = signal(false);

  protected readonly cosmicParticles = COSMIC_PARTICLES;

  protected readonly navItems: readonly NavRouteItem[] = [
    { path: '/asteroids', label: 'Asteroids', subsystem: 'NeoWs Radar', badge: 'NEO' },
    { path: '/space-weather', label: 'Space Weather', subsystem: 'DONKI Solar', badge: 'SWX' },
    { path: '/earth-events', label: 'Earth Hazards', subsystem: 'EONET v3 Geo', badge: 'GEO' },
    { path: '/apod-mars', label: 'Cosmic Imagery', subsystem: 'APOD & EPIC', badge: 'IMG' },
    { path: '/watchlist', label: 'Watchlist & Alerts', subsystem: 'Personal Ops', badge: 'OPS' },
  ];

  protected readonly activeNavIndex = computed(() =>
    this.navItems.findIndex((item) => this.activePath().startsWith(item.path))
  );

  constructor() {
    const destroyRef = inject(DestroyRef);

    this.router.events
      .pipe(
        filter((event): event is NavigationEnd => event instanceof NavigationEnd),
        takeUntilDestroyed()
      )
      .subscribe((event) => {
        this.activePath.set(normalizePath(event.urlAfterRedirects));
      });

    if (this.authStore.token()) {
      this.authStore
        .validateSession()
        .pipe(takeUntilDestroyed())
        .subscribe((profile) => {
          if (profile) {
            this.alertsStore.refreshUnreadCount();
          } else if (!this.authStore.isAuthenticated() && this.router.url.startsWith('/watchlist')) {
            void this.router.navigate(['/asteroids']);
          }
        });
    }

    afterRenderEffect(() => {
      const idx = this.activeNavIndex();
      this.mobileNavOpen();
      const links = this.railLinks();
      const activeEl = idx >= 0 ? links[idx]?.nativeElement : undefined;
      if (activeEl && activeEl.offsetHeight > 0) {
        this.indicatorTop.set(activeEl.offsetTop);
        this.indicatorHeight.set(activeEl.offsetHeight);
        this.indicatorVisible.set(true);
      } else {
        this.indicatorVisible.set(false);
      }
    });

    if (typeof window !== 'undefined') {
      const intervalId = window.setInterval(() => {
        this.utcClock.set(formatUtcClock(new Date()));
      }, 1000);
      destroyRef.onDestroy(() => {
        window.clearInterval(intervalId);
        this.activeRouteAnim?.cancel();
      });
    }
  }

  protected onRouteActivate(): void {
    if (typeof window === 'undefined') {
      return;
    }
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      const el = this.routeStage()?.nativeElement;
      if (el && typeof el.animate === 'function') {
        this.activeRouteAnim?.cancel();
        this.activeRouteAnim = el.animate([{ opacity: 0 }, { opacity: 1 }], {
          duration: 100,
          easing: 'linear',
          fill: 'both',
        });
      }
      return;
    }
    const el = this.routeStage()?.nativeElement;
    if (!el || typeof el.animate !== 'function') {
      return;
    }
    this.activeRouteAnim?.cancel();
    this.activeRouteAnim = el.animate(
      [
        { opacity: 0, transform: 'translateY(12px)' },
        { opacity: 1, transform: 'translateY(0)' },
      ],
      { duration: 460, easing: 'cubic-bezier(0.16, 1, 0.3, 1)', fill: 'both' }
    );
  }

  protected toggleMobileNav(): void {
    this.mobileNavOpen.update((open) => !open);
  }

  protected closeMobileNav(): void {
    this.mobileNavOpen.set(false);
  }
}

function normalizePath(url: string): string {
  const pathOnly = url.split('?')[0]?.split('#')[0] ?? '/asteroids';
  return pathOnly === '/' ? '/asteroids' : pathOnly;
}

function formatUtcClock(date: Date): string {
  const iso = date.toISOString();
  return `${iso.slice(0, 10)} ${iso.slice(11, 19)} UTC`;
}
