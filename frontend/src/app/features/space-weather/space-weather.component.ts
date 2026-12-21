import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { SpaceWeatherEventDto, SpaceWeatherType } from '../../core/models/telemetry.models';
import { TelemetryApiService } from '../../core/services/telemetry-api.service';
import { formatUtcTimestamp } from '../../core/telemetry/retry-format.util';

@Component({
  selector: 'app-space-weather',
  imports: [FormsModule],
  templateUrl: './space-weather.component.html',
  styleUrl: './space-weather.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SpaceWeatherComponent {
  private readonly telemetryApi = inject(TelemetryApiService);
  private readonly destroyRef = inject(DestroyRef);

  private readonly todayUtc = new Date().toISOString().slice(0, 10);

  protected readonly startDate = signal(subtractDaysIso(this.todayUtc, 7));
  protected readonly endDate = signal(this.todayUtc);
  protected readonly activeTypes = signal<readonly SpaceWeatherType[]>(['FLR', 'CME', 'GST']);
  protected readonly autoRefresh = signal(false);
  protected readonly refreshTick = signal(0);

  protected readonly eventTypes: readonly SpaceWeatherType[] = ['FLR', 'CME', 'GST'];

  protected readonly weatherResource = rxResource({
    params: () => ({
      startDate: this.startDate(),
      endDate: this.endDate(),
      tick: this.refreshTick(),
    }),
    stream: ({ params }) =>
      this.telemetryApi.getSpaceWeather({
        startDate: params.startDate,
        endDate: params.endDate,
      }),
  });

  protected readonly weatherEnvelope = computed(() =>
    this.weatherResource.hasValue() ? (this.weatherResource.value() ?? null) : null
  );

  protected readonly streamWarnings = computed(() => this.weatherEnvelope()?.warnings ?? []);

  protected readonly isDegraded = computed(
    () => Boolean(this.weatherEnvelope()?.stale) || this.streamWarnings().length > 0
  );

  protected readonly flrUnavailable = computed(() =>
    this.streamWarnings().some((warning) => warning.toUpperCase().startsWith('FLR'))
  );

  protected readonly isMay2024Preset = computed(
    () => this.startDate() === '2024-05-01' && this.endDate() === '2024-05-15'
  );

  protected readonly quietSunNote = computed<string | null>(() => {
    if (this.weatherResource.isLoading() || this.weatherResource.error() || !this.weatherEnvelope()) {
      return null;
    }
    const all = this.weatherEnvelope()?.data ?? [];
    const flrCount = all.filter((event) => event.type === 'FLR').length;
    const gstCount = all.filter((event) => event.type === 'GST').length;
    const zeroFlr = flrCount === 0 && !this.flrUnavailable();
    const zeroGst = gstCount === 0;
    if (zeroFlr && zeroGst) {
      return '0 solar flares and 0 geomagnetic storms recorded in this window.';
    }
    if (zeroFlr) {
      return '0 solar flares recorded in this window.';
    }
    if (zeroGst) {
      return '0 geomagnetic storms recorded in this window.';
    }
    return null;
  });

  protected readonly filteredEvents = computed(() => {
    const events = this.weatherEnvelope()?.data ?? [];
    const allowed = new Set<string>(this.activeTypes());
    return events.filter((event) => allowed.has(event.type));
  });

  protected readonly totalSolarEvents = computed(() => this.filteredEvents().length);

  protected readonly activeRegionsCount = computed(() => {
    const regions = new Set<number>();
    for (const event of this.filteredEvents()) {
      if (event.activeRegionNum !== null && event.activeRegionNum !== undefined) {
        regions.add(event.activeRegionNum);
      }
    }
    return regions.size;
  });

  protected readonly peakFlareClass = computed(() => {
    const flares = this.filteredEvents().filter(
      (event) => event.type === 'FLR' && Boolean(event.classType)
    );
    if (flares.length === 0) {
      return this.flrUnavailable() ? 'Unavailable' : 'None';
    }
    return flares.reduce((peak, current) =>
      flareScore(current.classType) > flareScore(peak.classType) ? current : peak
    ).classType!;
  });

  constructor() {
    if (typeof window !== 'undefined') {
      const intervalId = window.setInterval(() => {
        if (this.autoRefresh()) {
          this.refreshTick.update((v) => v + 1);
        }
      }, 60_000);
      this.destroyRef.onDestroy(() => window.clearInterval(intervalId));
    }
  }

  protected isTypeEnabled(type: SpaceWeatherType): boolean {
    return this.activeTypes().includes(type);
  }

  protected toggleType(type: SpaceWeatherType): void {
    this.activeTypes.update((current) => {
      if (current.includes(type)) {
        return current.length > 1 ? current.filter((item) => item !== type) : current;
      }
      return [...current, type];
    });
  }

  protected manualRefresh(): void {
    this.refreshTick.update((v) => v + 1);
  }

  protected toggleAutoRefresh(): void {
    this.autoRefresh.update((v) => !v);
  }

  protected formatTimestamp(iso: string | null): string {
    return formatUtcTimestamp(iso);
  }

  protected applyMay2024Preset(): void {
    this.startDate.set('2024-05-01');
    this.endDate.set('2024-05-15');
    this.activeTypes.set(['FLR', 'CME', 'GST']);
  }

  protected resetRecentWindow(): void {
    this.startDate.set(subtractDaysIso(this.todayUtc, 7));
    this.endDate.set(this.todayUtc);
  }

  protected primaryTimeLabel(event: SpaceWeatherEventDto): string {
    return event.type === 'CME' ? 'START TIME' : 'PEAK / START';
  }

  protected secondaryMetricLabel(event: SpaceWeatherEventDto): string {
    if (event.type === 'CME') {
      return 'SPEED / WIDTH';
    }
    if (event.type === 'GST') {
      return 'WINDOW';
    }
    return 'END';
  }

  protected secondaryMetricValue(event: SpaceWeatherEventDto): string {
    if (event.type === 'CME') {
      const hasSpeed = event.cmeSpeedKms !== null && event.cmeSpeedKms !== undefined;
      const hasAngle = event.cmeHalfAngleDeg !== null && event.cmeHalfAngleDeg !== undefined;
      if (hasSpeed && hasAngle) {
        return `${Math.round(event.cmeSpeedKms!)} km/s · ${Math.round(event.cmeHalfAngleDeg!)}°`;
      }
      if (hasSpeed) {
        return `${Math.round(event.cmeSpeedKms!)} km/s`;
      }
      if (hasAngle) {
        return `${Math.round(event.cmeHalfAngleDeg!)}° half-angle`;
      }
      return 'Point-in-time';
    }
    if (event.type === 'GST') {
      return event.endTime ? formatUtcTimestamp(event.endTime) : 'Point-in-time';
    }
    return event.endTime ? formatUtcTimestamp(event.endTime) : 'Ongoing';
  }

  protected severityTier(event: SpaceWeatherEventDto): 'critical' | 'caution' | 'nominal' {
    const cls = (event.classType ?? '').trim().toUpperCase();
    if (cls.startsWith('X')) {
      return 'critical';
    }
    if (cls.startsWith('M')) {
      return 'caution';
    }
    if (event.type === 'GST') {
      const kpMatch = /kp\s*([0-9.]+)/i.exec(cls);
      const kp = kpMatch ? Number(kpMatch[1]) : 0;
      if (kp >= 7) {
        return 'critical';
      }
      if (kp >= 5) {
        return 'caution';
      }
    }
    return 'nominal';
  }
}

function flareScore(classType: string | null): number {
  if (!classType) {
    return 0;
  }
  const normalized = classType.trim().toUpperCase();
  const rankMap: Record<string, number> = { A: 1, B: 2, C: 3, M: 4, X: 5 };
  const letter = normalized.charAt(0);
  const rank = rankMap[letter] ?? 0;
  const magnitude = Number.parseFloat(normalized.slice(1)) || 0;
  return rank * 1000 + magnitude;
}

function subtractDaysIso(isoDate: string, days: number): string {
  const date = new Date(`${isoDate}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() - days);
  return date.toISOString().slice(0, 10);
}
