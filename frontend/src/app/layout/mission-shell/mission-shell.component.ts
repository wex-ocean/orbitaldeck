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
  private readonly router = inject(Router);
  protected readonly authStore = inject(AuthStore);
  protected readonly telemetryStatus = inject(TelemetryStatusStore);

  private readonly routeStage = viewChild<ElementRef<HTMLDivElement>>('routeStage');
  private readonly railLinks = viewChildren<ElementRef<HTMLAnchorElement>>('railLink');

  private activeRouteAnim: Animation | null = null;

  protected readonly mobileNavOpen = signal(false);
  protected readonly utcClock = signal(formatUtcClock(new Date()));
  protected readonly activePath = signal(normalizePath(this.router.url));

  protected readonly indicatorTop = signal(0);
  protected readonly indicatorHeight = signal(0);
  protected readonly indicatorVisible = signal(false);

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
      return;
    }
    const el = this.routeStage()?.nativeElement;
    if (!el || typeof el.animate !== 'function') {
      return;
    }
    this.activeRouteAnim?.cancel();
    this.activeRouteAnim = el.animate(
      [
        { opacity: 0, transform: 'translateY(8px)' },
        { opacity: 1, transform: 'translateY(0)' },
      ],
      { duration: 280, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' }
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
