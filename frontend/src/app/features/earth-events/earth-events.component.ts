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
import { TelemetryStatusStore } from '../../core/telemetry/telemetry-status.store';

type CategoryFilter = 'all' | 'wildfires' | 'severeStorms' | 'volcanoes';
type StatusFilter = 'open' | 'closed' | 'all';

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

  protected readonly features = computed(
    () => this.eventsResource.value()?.data.features ?? []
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
        worldCopyJump: true,
      });

      L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png', {
        attribution: '&copy; OpenStreetMap contributors &copy; CARTO',
        maxZoom: 18,
      }).addTo(map);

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
      const items = this.features();
      this.renderFeaturesOnMap(items);
    });
  }

  protected setDays(value: string | number): void {
    const parsed = Number(value);
    if (parsed === 7 || parsed === 14 || parsed === 30) {
      this.days.set(parsed);
    }
  }

  protected focusFeature(feature: EonetFeatureDto): void {
    const id = feature.properties.id;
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

  protected watchEvent(feature: EonetFeatureDto): void {
    if (!this.authStore.isAuthenticated()) {
      this.telemetryStatus.pushToast({
        severity: 'info',
        title: 'Operator Sign-In Required',
        message: 'Sign in to track EONET Earth hazard events.',
      });
      this.authStore.openAuthModal();
      return;
    }

    const props = feature.properties;
    const categoryId = props.categories[0]?.id ?? 'general';
    this.watchingId.set(props.id);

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

  private renderFeaturesOnMap(items: EonetFeatureDto[]): void {
    const group = this.featureLayerGroup;
    if (!group) {
      return;
    }
    group.clearLayers();
    this.layerByEventId.clear();

    for (const feature of items) {
      const geometry = feature.geometry;
      if (!geometry) {
        continue;
      }
      const color = this.categoryColor(feature);
      const popupHtml = buildPopupHtml(feature);
      let layer: L.Layer | null = null;

      if (geometry.type === 'Point' && Array.isArray(geometry.coordinates)) {
        const coords = geometry.coordinates as number[];
        if (coords.length >= 2) {
          const marker = L.circleMarker([coords[1], coords[0]], {
            radius: 7,
            color,
            weight: 2,
            fillColor: color,
            fillOpacity: 0.65,
          }).bindPopup(popupHtml);
          marker.on('click', () => this.selectedEventId.set(feature.properties.id));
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
        geoLayer.on('click', () => this.selectedEventId.set(feature.properties.id));
        layer = geoLayer;
      }

      if (layer) {
        layer.addTo(group);
        this.layerByEventId.set(feature.properties.id, layer);
      }
    }
  }
}

function colorForCategory(categoryId: string): string {
  switch (categoryId) {
    case 'wildfires':
      return '#F43F5E';
    case 'severeStorms':
      return '#3B82F6';
    case 'volcanoes':
      return '#F59E0B';
    default:
      return '#8B5CF6';
  }
}

function buildPopupHtml(feature: EonetFeatureDto): string {
  const props = feature.properties;
  const cat = props.categories[0]?.title ?? 'Earth Event';
  return `
    <div style="min-width:190px;font-family:Inter,sans-serif;color:#F8FAFC;">
      <div style="font-size:11px;letter-spacing:0.06em;text-transform:uppercase;color:#38BDF8;">
        ${escapeHtml(cat)} · ${escapeHtml(props.status || 'open')}
      </div>
      <div style="font-weight:600;margin-top:4px;color:#F8FAFC;">${escapeHtml(props.title)}</div>
      <div style="font-size:11px;color:#94A3B8;margin-top:4px;font-family:JetBrains Mono,monospace;">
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
