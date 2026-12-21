import { DecimalPipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  debounced,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ECElementEvent, EChartsCoreOption } from 'echarts/core';
import { NgxEchartsDirective } from 'ngx-echarts';
import { AuthStore } from '../../core/auth/auth.store';
import {
  AsteroidDetailDto,
  AsteroidSummaryDto,
  CloseApproachDto,
  PagedResponse,
  TelemetryEnvelope,
} from '../../core/models/telemetry.models';
import { TelemetryApiService } from '../../core/services/telemetry-api.service';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';

@Component({
  selector: 'app-asteroids',
  imports: [DecimalPipe, FormsModule, NgxEchartsDirective],
  templateUrl: './asteroids.component.html',
  styleUrl: './asteroids.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '(document:keydown.escape)': 'onEscape()',
  },
})
export class AsteroidsComponent {
  private readonly telemetryApi = inject(TelemetryApiService);
  private readonly telemetryStatus = inject(TelemetryStatusStore);
  protected readonly authStore = inject(AuthStore);

  private readonly todayUtc = new Date().toISOString().slice(0, 10);

  protected readonly startDate = signal(this.todayUtc);
  protected readonly endDate = signal(addDaysIso(this.todayUtc, 6));
  protected readonly hazardousOnly = signal(false);
  protected readonly sortBy = signal<'missDistance' | 'diameter'>('missDistance');
  protected readonly sortDir = signal<'asc' | 'desc'>('asc');
  protected readonly page = signal(0);
  protected readonly size = signal(20);
  protected readonly searchTerm = signal('');

  protected readonly debouncedSearch = debounced(this.searchTerm, 350);

  protected readonly selectedNeoId = linkedSignal<string, string | null>({
    source: () =>
      [
        this.startDate(),
        this.endDate(),
        this.hazardousOnly(),
        this.sortBy(),
        this.sortDir(),
        this.page(),
        this.debouncedSearch.value() ?? '',
      ].join('|'),
    computation: () => null,
  });

  protected readonly feedResource = httpResource<
    TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>>
  >(() => ({
    url: '/api/v1/asteroids/feed',
    params: {
      startDate: this.startDate(),
      endDate: this.endDate(),
      hazardousOnly: this.hazardousOnly(),
      sortBy: this.sortBy(),
      sortDir: this.sortDir(),
      page: this.page(),
      size: this.size(),
    },
  }));

  protected readonly detailResource = httpResource<TelemetryEnvelope<AsteroidDetailDto>>(() => {
    const neoId = this.selectedNeoId();
    if (!neoId) {
      return undefined;
    }
    return {
      url: `/api/v1/asteroids/${encodeURIComponent(neoId)}`,
    };
  });

  protected readonly pagedData = computed(() =>
    this.feedResource.hasValue() ? (this.feedResource.value()?.data ?? null) : null
  );

  protected readonly detailData = computed(() =>
    this.detailResource.hasValue() ? (this.detailResource.value()?.data ?? null) : null
  );

  protected readonly approachFilter = signal<'upcoming' | 'all'>('upcoming');

  protected readonly displayedApproaches = computed<CloseApproachDto[]>(() => {
    const all = this.detailData()?.closeApproaches ?? [];
    if (all.length === 0) {
      return [];
    }
    const anchorDate = this.startDate() < this.todayUtc ? this.startDate() : this.todayUtc;
    const isEarth = (a: CloseApproachDto) => (a.orbitingBody ?? '').toLowerCase() === 'earth';

    if (this.approachFilter() === 'upcoming') {
      const upcoming = all.filter((a) => a.closeApproachDate >= anchorDate);
      if (upcoming.length > 0) {
        return [...upcoming]
          .sort((a, b) => {
            const bodyDiff = Number(isEarth(b)) - Number(isEarth(a));
            if (bodyDiff !== 0) {
              return bodyDiff;
            }
            return a.closeApproachDate.localeCompare(b.closeApproachDate);
          })
          .slice(0, 8);
      }
      return [...all]
        .sort((a, b) => b.closeApproachDate.localeCompare(a.closeApproachDate))
        .slice(0, 8);
    }

    const todayMs = Date.parse(`${this.todayUtc}T00:00:00Z`);
    return [...all].sort((a, b) => {
      const bodyDiff = Number(isEarth(b)) - Number(isEarth(a));
      if (bodyDiff !== 0) {
        return bodyDiff;
      }
      const distA = Math.abs(Date.parse(`${a.closeApproachDate}T00:00:00Z`) - todayMs);
      const distB = Math.abs(Date.parse(`${b.closeApproachDate}T00:00:00Z`) - todayMs);
      return distA - distB;
    });
  });

  protected readonly visibleAsteroids = computed(() => {
    const items = this.pagedData()?.content ?? [];
    const query = (this.debouncedSearch.value() ?? '').trim().toLowerCase();
    if (!query) {
      return items;
    }
    return items.filter(
      (item) =>
        item.name.toLowerCase().includes(query) ||
        item.neoReferenceId.toLowerCase().includes(query)
    );
  });

  protected readonly totalObjectsKpi = computed(() => {
    const query = (this.debouncedSearch.value() ?? '').trim();
    if (query) {
      return this.visibleAsteroids().length;
    }
    return this.pagedData()?.totalElements ?? 0;
  });

  protected readonly hazardousCountKpi = computed(
    () => this.visibleAsteroids().filter((item) => item.hazardous).length
  );

  protected readonly closestApproachKpi = computed(() => {
    const items = this.visibleAsteroids();
    if (items.length === 0) {
      return null;
    }
    return items.reduce((closest, current) =>
      current.lunarDistance < closest.lunarDistance ? current : closest
    );
  });

  protected readonly chartOption = computed<EChartsCoreOption>(() => {
    const items = this.visibleAsteroids();
    const nominalPoints = items
      .filter((item) => !item.hazardous)
      .map((item) => [
        Number(item.avgDiameterKm.toFixed(4)),
        Number(item.lunarDistance.toFixed(3)),
        item.neoReferenceId,
        item.name,
        item.missDistanceKm,
        item.closeApproachDate,
      ]);
    const hazardousPoints = items
      .filter((item) => item.hazardous)
      .map((item) => [
        Number(item.avgDiameterKm.toFixed(4)),
        Number(item.lunarDistance.toFixed(3)),
        item.neoReferenceId,
        item.name,
        item.missDistanceKm,
        item.closeApproachDate,
      ]);

    return {
      backgroundColor: 'transparent',
      animationDuration: 320,
      animationEasing: 'cubicOut',
      animationDurationUpdate: 0,
      tooltip: {
        trigger: 'item',
        backgroundColor: '#0D0D1A',
        borderColor: '#6366F1',
        borderWidth: 1,
        textStyle: {
          color: '#F8FAFC',
          fontFamily: 'JetBrains Mono, monospace',
          fontSize: 12,
        },
        formatter: (params: unknown) => {
          const p = params as { seriesName?: string; value?: (string | number)[] };
          const v = p.value ?? [];
          return [
            `<strong>${v[3] ?? 'Object'}</strong>`,
            `ID: ${v[2] ?? '-'}`,
            `Classification: ${p.seriesName ?? '-'}`,
            `Avg Diameter: ${v[0] ?? 0} km`,
            `Miss Distance: ${v[1] ?? 0} LD`,
            `Approach: ${v[5] ?? '-'}`,
          ].join('<br/>');
        },
      },
      legend: {
        top: 2,
        right: 12,
        textStyle: { color: '#94A3B8', fontFamily: 'Inter, sans-serif' },
      },
      grid: { left: 52, right: 20, top: 34, bottom: 40 },
      xAxis: {
        type: 'value',
        name: 'Avg Diameter (km)',
        nameLocation: 'middle',
        nameGap: 26,
        nameTextStyle: { color: '#94A3B8', fontFamily: 'JetBrains Mono, monospace' },
        axisLabel: { color: '#94A3B8', fontFamily: 'JetBrains Mono, monospace' },
        axisLine: { lineStyle: { color: '#1E293B' } },
        axisTick: { lineStyle: { color: '#1E293B' } },
        splitLine: { lineStyle: { color: '#1E293B', type: 'dashed' } },
      },
      yAxis: {
        type: 'value',
        name: 'Miss Distance (LD)',
        nameTextStyle: { color: '#94A3B8', fontFamily: 'JetBrains Mono, monospace' },
        axisLabel: { color: '#94A3B8', fontFamily: 'JetBrains Mono, monospace' },
        axisLine: { lineStyle: { color: '#1E293B' } },
        axisTick: { lineStyle: { color: '#1E293B' } },
        splitLine: { lineStyle: { color: '#1E293B', type: 'dashed' } },
      },
      series: [
        {
          name: 'Nominal',
          type: 'scatter',
          symbolSize: 10,
          itemStyle: {
            color: '#38BDF8',
            borderColor: '#04040A',
            borderWidth: 1,
          },
          data: nominalPoints,
        },
        {
          name: 'Hazardous',
          type: 'scatter',
          symbolSize: 13,
          itemStyle: {
            color: '#F43F5E',
            borderColor: '#04040A',
            borderWidth: 1,
          },
          data: hazardousPoints,
        },
      ],
    };
  });

  // Watchlist Modal State
  protected readonly watchlistModalTarget = signal<AsteroidSummaryDto | null>(null);
  protected readonly thresholdLunarDist = signal(5);
  protected readonly notifyOnHazardous = signal(true);
  protected readonly savingWatchlist = signal(false);

  protected onStartDateChange(nextStart: string): void {
    if (!nextStart) {
      return;
    }
    this.startDate.set(nextStart);
    const currentEnd = this.endDate();
    if (currentEnd < nextStart || diffDaysIso(nextStart, currentEnd) > 7) {
      this.endDate.set(addDaysIso(nextStart, 6));
    }
    this.page.set(0);
  }

  protected onEndDateChange(nextEnd: string): void {
    if (!nextEnd) {
      return;
    }
    const start = this.startDate();
    if (nextEnd < start) {
      this.endDate.set(start);
    } else if (diffDaysIso(start, nextEnd) > 7) {
      this.endDate.set(addDaysIso(start, 7));
      this.telemetryStatus.pushToast({
        severity: 'warning',
        title: '7-Day Span Enforced',
        message: 'NASA NeoWs feed queries are capped at a 7-day range.',
      });
    } else {
      this.endDate.set(nextEnd);
    }
    this.page.set(0);
  }

  protected toggleHazardousOnly(): void {
    this.hazardousOnly.update((value) => !value);
    this.page.set(0);
  }

  protected changeSort(column: 'missDistance' | 'diameter'): void {
    if (this.sortBy() === column) {
      this.sortDir.update((dir) => (dir === 'asc' ? 'desc' : 'asc'));
    } else {
      this.sortBy.set(column);
      this.sortDir.set('asc');
    }
    this.page.set(0);
  }

  protected goToPage(nextPage: number): void {
    const totalPages = this.pagedData()?.totalPages ?? 0;
    if (nextPage >= 0 && nextPage < totalPages) {
      this.page.set(nextPage);
    }
  }

  protected selectAsteroid(neoId: string): void {
    this.approachFilter.set('upcoming');
    this.selectedNeoId.set(neoId);
  }

  protected closeDetail(): void {
    this.selectedNeoId.set(null);
  }

  protected onEscape(): void {
    if (this.watchlistModalTarget()) {
      this.closeWatchlistModal();
    } else if (this.selectedNeoId()) {
      this.closeDetail();
    }
  }

  protected formatOrbitalMetric(
    raw: string | null | undefined,
    decimals: number,
    unit = ''
  ): string {
    if (raw === null || raw === undefined || !raw.trim()) {
      return '—';
    }
    const num = Number(raw.trim());
    if (!Number.isFinite(num)) {
      return '—';
    }
    return `${num.toFixed(decimals)}${unit}`;
  }

  protected onChartClick(event: ECElementEvent): void {
    const raw = event.value;
    if (Array.isArray(raw) && typeof raw[2] === 'string') {
      this.selectAsteroid(raw[2]);
    }
  }

  protected openWatchlistModal(asteroid: AsteroidSummaryDto): void {
    if (!this.authStore.isAuthenticated()) {
      this.telemetryStatus.pushToast({
        severity: 'info',
        title: 'Operator Sign-In Required',
        message: 'Sign in to add near-Earth objects to your personal watchlist.',
      });
      this.authStore.openAuthModal();
      return;
    }

    this.watchlistModalTarget.set(asteroid);
    this.thresholdLunarDist.set(Math.max(0.1, Number(asteroid.lunarDistance.toFixed(2))));
    this.notifyOnHazardous.set(true);
  }

  protected closeWatchlistModal(): void {
    this.watchlistModalTarget.set(null);
  }

  protected saveToWatchlist(): void {
    const target = this.watchlistModalTarget();
    if (!target || this.savingWatchlist()) {
      return;
    }

    this.savingWatchlist.set(true);
    this.telemetryApi
      .addWatchlistAsteroid({
        neoReferenceId: target.neoReferenceId,
        asteroidName: target.name,
        alertThresholdLunarDist: Math.max(0.0001, Number(this.thresholdLunarDist()) || 1),
        notifyOnHazardous: this.notifyOnHazardous(),
      })
      .subscribe({
        next: () => {
          this.savingWatchlist.set(false);
          this.watchlistModalTarget.set(null);
          this.telemetryStatus.pushToast({
            severity: 'info',
            title: 'Asteroid Tracked',
            message: `${target.name} added to your operator watchlist.`,
          });
        },
        error: () => {
          this.savingWatchlist.set(false);
        },
      });
  }
}

function addDaysIso(isoDate: string, days: number): string {
  const date = new Date(`${isoDate}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

function diffDaysIso(startIso: string, endIso: string): number {
  const startMs = Date.parse(`${startIso}T00:00:00Z`);
  const endMs = Date.parse(`${endIso}T00:00:00Z`);
  return Math.round((endMs - startMs) / 86_400_000);
}
