import { httpResource } from '@angular/common/http';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import * as L from 'leaflet';
import { AuthStore } from '../../core/auth/auth.store';
import {
  EonetFeatureCollectionDto,
  EonetFeatureDto,
  TelemetryEnvelope,
} from '../../core/models/telemetry.models';
import { TelemetryApiService } from '../../core/services/telemetry-api.service';
import { formatUtcTimestamp, parseUtcMillis } from '../../core/telemetry/retry-format.util';
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';

type CategoryFilter = 'all' | 'wildfires' | 'seaLakeIce' | 'severeStorms' | 'volcanoes';
type StatusFilter = 'open' | 'closed' | 'all';

export interface GroupedEonetEvent {
  readonly id: string;
  readonly latest: EonetFeatureDto;
  readonly observationCount: number;
  readonly trackCoords: readonly [number, number][];
  readonly latestTimestamp: number;
}

@Component({
  selector: 'app-earth-events',
  imports: [FormsModule],
  templateUrl: './earth-events.component.html',
  styleUrl: './earth-events.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EarthEventsComponent {
  private readonly telemetryApi = inject(TelemetryApiService);
  private readonly telemetryStatus = inject(TelemetryStatusStore);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly authStore = inject(AuthStore);

  private readonly mapHost = viewChild.required<ElementRef<HTMLDivElement>>('mapHost');
  private readonly eventCardEls = viewChildren<ElementRef<HTMLElement>>('eventCard');

  protected readonly legendItems: readonly { id: CategoryFilter; label: string; color: string }[] = [
    { id: 'wildfires', label: 'Wildfires', color: '#F43F5E' },
    { id: 'seaLakeIce', label: 'Sea & Lake Ice', color: '#8B5CF6' },
    { id: 'severeStorms', label: 'Severe Storms', color: '#3B82F6' },
    { id: 'volcanoes', label: 'Volcanoes', color: '#F59E0B' },
  ];

  protected readonly category = signal<CategoryFilter>('all');
  protected readonly status = signal<StatusFilter>('open');
  protected readonly days = signal<7 | 14 | 30>(14);
  protected readonly selectedEventId = signal<string | null>(null);
  protected readonly watchingId = signal<string | null>(null);

  protected readonly eventsResource = httpResource<TelemetryEnvelope<EonetFeatureCollectionDto>>(
    () => {
      const params: Record<string, string | number> = { days: this.days() };
      if (this.category() !== 'all') {
        params['category'] = this.category();
      }
      if (this.status() !== 'all') {
        params['status'] = this.status();
      }
      return {
        url: '/api/v1/earth-events',
        params,
      };
    }
  );

  protected readonly rawFeatures = computed(() =>
    this.eventsResource.hasValue() ? (this.eventsResource.value()?.data.features ?? []) : []
  );

  protected readonly groupedEvents = computed<GroupedEonetEvent[]>(() =>
    deduplicateEonetFeatures(this.rawFeatures())
  );

  private map: L.Map | null = null;
  private featureLayerGroup: L.LayerGroup | null = null;
  private readonly layerByEventId = new Map<string, L.Layer>();
  private readonly mapReady = signal(false);

  constructor() {
    afterNextRender(() => {
      const host = this.mapHost().nativeElement;
      const map = L.map(host, {
        center: [16, 0],
        zoom: 2,
        minZoom: 2,
        maxZoom: 16,
        worldCopyJump: true,
      });

      L.tileLayer(
        'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}',
        {
          attribution: 'Tiles &copy; Esri &mdash; Esri, DeLorme, NAVTEQ',
          maxZoom: 16,
          zIndex: 1,
        }
      ).addTo(map);

      L.tileLayer(
        'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}',
        {
          attribution: '',
          maxZoom: 16,
          zIndex: 2,
          opacity: 0.85,
        }
      ).addTo(map);

      this.featureLayerGroup = L.layerGroup().addTo(map);
      this.map = map;
      this.mapReady.set(true);

      this.destroyRef.onDestroy(() => {
        this.layerByEventId.clear();
        map.remove();
        this.map = null;
      });
    });

    effect(() => {
      if (!this.mapReady() || !this.featureLayerGroup) {
        return;
      }
      const items = this.groupedEvents();
      this.renderEventsOnMap(items);
    });
  }

  protected setDays(value: string | number): void {
    const parsed = Number(value);
    if (parsed === 7 || parsed === 14 || parsed === 30) {
      this.days.set(parsed);
    }
  }

  protected focusEvent(event: GroupedEonetEvent): void {
    const id = event.id;
    this.selectedEventId.set(id);

    const layer = this.layerByEventId.get(id);
    if (!this.map || !layer) {
      return;
    }

    if (layer instanceof L.CircleMarker) {
      this.map.flyTo(layer.getLatLng(), Math.max(this.map.getZoom(), 5), { duration: 0.65 });
      layer.openPopup();
    } else if ('getBounds' in layer && typeof (layer as L.Polygon).getBounds === 'function') {
      const bounds = (layer as L.Polygon).getBounds();
      if (bounds.isValid()) {
        this.map.fitBounds(bounds.pad(0.3), { maxZoom: 7 });
      }
      layer.openPopup();
    }
  }

  protected watchEvent(event: GroupedEonetEvent): void {
    if (!this.authStore.isAuthenticated()) {
      this.telemetryStatus.pushToast({
        severity: 'info',
        title: 'Operator Sign-In Required',
        message: 'Sign in to track EONET Earth hazard events.',
      });
      this.authStore.openAuthModal();
      return;
    }

    const props = event.latest.properties;
    const categoryId = props.categories[0]?.id ?? 'general';
    this.watchingId.set(event.id);

    this.telemetryApi
      .addWatchedEvent({
        eonetEventId: props.id,
        title: props.title,
        categoryId,
        lastSeenStatus: props.status || 'open',
      })
      .subscribe({
        next: () => {
          this.watchingId.set(null);
          this.telemetryStatus.pushToast({
            severity: 'info',
            title: 'Event Watched',
            message: `${props.title} pinned to your operator watchlist.`,
          });
        },
        error: () => {
          this.watchingId.set(null);
        },
      });
  }

  protected categoryColor(feature: EonetFeatureDto): string {
    const id = feature.properties.categories[0]?.id ?? '';
    return colorForCategory(id);
  }

  protected formatEventDate(date: string | null | undefined): string {
    return formatUtcTimestamp(date);
  }

  protected toggleLegendCategory(cat: CategoryFilter): void {
    this.category.set(this.category() === cat ? 'all' : cat);
  }

  private selectEventFromMap(eventId: string): void {
    this.selectedEventId.set(eventId);
    if (typeof window === 'undefined' || typeof requestAnimationFrame !== 'function') {
      return;
    }
    requestAnimationFrame(() => {
      const target = this.eventCardEls().find(
        (ref) => ref.nativeElement.dataset['eventId'] === eventId
      )?.nativeElement;
      target?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    });
  }

  private renderEventsOnMap(items: GroupedEonetEvent[]): void {
    const group = this.featureLayerGroup;
    if (!group) {
      return;
    }
    group.clearLayers();
    this.layerByEventId.clear();

    for (const item of items) {
      const feature = item.latest;
      const geometry = feature.geometry;
      if (!geometry) {
        continue;
      }
      const color = this.categoryColor(feature);
      const popupHtml = buildPopupHtml(item);
      let layer: L.Layer | null = null;

      if (item.trackCoords.length >= 2) {
        L.polyline([...item.trackCoords], {
          color,
          weight: 1.75,
          opacity: 0.52,
          dashArray: '4 6',
          interactive: false,
        }).addTo(group);
      }

      if (geometry.type === 'Point' && Array.isArray(geometry.coordinates)) {
        const coords = geometry.coordinates as number[];
        if (coords.length >= 2) {
          const marker = L.circleMarker([coords[1], coords[0]], {
            radius: 7,
            color,
            weight: 2,
            fillColor: color,
            fillOpacity: 0.68,
          }).bindPopup(popupHtml);
          marker.on('click', () => this.selectEventFromMap(item.id));
          layer = marker;
        }
      } else if (geometry.type === 'Polygon') {
        const geoJsonFeature = {
          type: 'Feature',
          geometry: {
            type: 'Polygon',
            coordinates: geometry.coordinates,
          },
          properties: feature.properties,
        };
        const geoLayer = L.geoJSON(geoJsonFeature as never, {
          style: {
            color,
            weight: 2,
            fillColor: color,
            fillOpacity: 0.25,
          },
        }).bindPopup(popupHtml);
        geoLayer.on('click', () => this.selectEventFromMap(item.id));
        layer = geoLayer;
      }

      if (layer) {
        layer.addTo(group);
        this.layerByEventId.set(item.id, layer);
      }
    }
  }
}

function deduplicateEonetFeatures(features: EonetFeatureDto[]): GroupedEonetEvent[] {
  const byId = new Map<string, { feature: EonetFeatureDto; index: number; ts: number }[]>();

  features.forEach((feature, index) => {
    const id = feature.properties.id || `event-${index}`;
    const parsedTs = parseUtcMillis(feature.properties.date);
    const ts = Number.isNaN(parsedTs) ? Number.NEGATIVE_INFINITY : parsedTs;
    const bucket = byId.get(id);
    if (bucket) {
      bucket.push({ feature, index, ts });
    } else {
      byId.set(id, [{ feature, index, ts }]);
    }
  });

  const grouped: GroupedEonetEvent[] = [];

  for (const [id, entries] of byId.entries()) {
    entries.sort((a, b) => (a.ts === b.ts ? a.index - b.index : a.ts - b.ts));
    const latestEntry = entries[entries.length - 1];

    const trackCoords: [number, number][] = [];
    for (const entry of entries) {
      const geom = entry.feature.geometry;
      if (geom?.type === 'Point' && Array.isArray(geom.coordinates)) {
        const coords = geom.coordinates as number[];
        if (coords.length >= 2) {
          const lat = coords[1];
          const lng = coords[0];
          const prev = trackCoords[trackCoords.length - 1];
          if (!prev || prev[0] !== lat || prev[1] !== lng) {
            trackCoords.push([lat, lng]);
          }
        }
      }
    }

    grouped.push({
      id,
      latest: latestEntry.feature,
      observationCount: entries.length,
      trackCoords,
      latestTimestamp: latestEntry.ts,
    });
  }

  grouped.sort((a, b) => {
    if (a.latestTimestamp === b.latestTimestamp) {
      return a.latest.properties.title.localeCompare(b.latest.properties.title);
    }
    return b.latestTimestamp - a.latestTimestamp;
  });

  return grouped;
}

function colorForCategory(categoryId: string): string {
  switch (categoryId) {
    case 'wildfires':
      return '#F43F5E';
    case 'seaLakeIce':
      return '#8B5CF6';
    case 'severeStorms':
      return '#3B82F6';
    case 'volcanoes':
      return '#F59E0B';
    default:
      return '#8B5CF6';
  }
}

function buildPopupHtml(event: GroupedEonetEvent): string {
  const props = event.latest.properties;
  const cat = props.categories[0]?.title ?? 'Earth Event';
  const updated = formatUtcTimestamp(props.date);
  const trackLine =
    event.observationCount > 1
      ? ` · ${event.observationCount} track pts`
      : '';
  return `
    <div style="min-width:200px;font-family:Inter,sans-serif;color:#F8FAFC;">
      <div style="font-size:11px;letter-spacing:0.06em;text-transform:uppercase;color:#38BDF8;">
        ${escapeHtml(cat)} · ${escapeHtml(props.status || 'open')}
      </div>
      <div style="font-weight:600;margin-top:4px;color:#F8FAFC;">${escapeHtml(props.title)}</div>
      <div style="font-size:11px;color:#CBD5E1;margin-top:4px;font-family:JetBrains Mono,monospace;">
        ${escapeHtml(updated)}${escapeHtml(trackLine)}
      </div>
      <div style="font-size:11px;color:#94A3B8;margin-top:2px;font-family:JetBrains Mono,monospace;">
        ID: ${escapeHtml(props.id)}
      </div>
    </div>
  `;
}

function escapeHtml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}
