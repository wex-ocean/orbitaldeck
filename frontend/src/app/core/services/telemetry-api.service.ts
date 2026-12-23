import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AcknowledgeAllAlertsResponse,
  ApodDto,
  AsteroidDetailDto,
  AsteroidSummaryDto,
  CreateWatchedEventRequest,
  CreateWatchlistAsteroidRequest,
  EonetFeatureCollectionDto,
  MarsGalleryDto,
  PagedResponse,
  SpaceWeatherEventDto,
  TelemetryEnvelope,
  UpdateWatchlistAsteroidRequest,
  UserProfileDto,
  WatchedEventDto,
  WatchlistAlertDto,
  WatchlistAlertInboxDto,
  WatchlistAsteroidDto,
} from '../models/telemetry.models';

export interface AsteroidFeedQuery {
  startDate?: string;
  endDate?: string;
  hazardousOnly?: boolean;
  sortBy?: 'missDistance' | 'diameter';
  sortDir?: 'asc' | 'desc';
  page?: number;
  size?: number;
}

export interface EarthEventsQuery {
  category?: string;
  status?: string;
  days?: number;
  bbox?: string;
}

@Injectable({ providedIn: 'root' })
export class TelemetryApiService {
  private readonly http = inject(HttpClient);

  getApod(params?: { date?: string; count?: number }): Observable<TelemetryEnvelope<ApodDto[]>> {
    let httpParams = new HttpParams();
    if (params?.date) {
      httpParams = httpParams.set('date', params.date);
    }
    if (params?.count !== undefined) {
      httpParams = httpParams.set('count', params.count);
    }
    return this.http.get<TelemetryEnvelope<ApodDto[]>>('/api/v1/apod', { params: httpParams });
  }

  getAsteroidFeed(
    query?: AsteroidFeedQuery
  ): Observable<TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>>> {
    let httpParams = new HttpParams();
    if (query?.startDate) {
      httpParams = httpParams.set('startDate', query.startDate);
    }
    if (query?.endDate) {
      httpParams = httpParams.set('endDate', query.endDate);
    }
    if (query?.hazardousOnly !== undefined) {
      httpParams = httpParams.set('hazardousOnly', query.hazardousOnly);
    }
    if (query?.sortBy) {
      httpParams = httpParams.set('sortBy', query.sortBy);
    }
    if (query?.sortDir) {
      httpParams = httpParams.set('sortDir', query.sortDir);
    }
    if (query?.page !== undefined) {
      httpParams = httpParams.set('page', query.page);
    }
    if (query?.size !== undefined) {
      httpParams = httpParams.set('size', query.size);
    }
    return this.http.get<TelemetryEnvelope<PagedResponse<AsteroidSummaryDto>>>(
      '/api/v1/asteroids/feed',
      { params: httpParams }
    );
  }

  getAsteroidDetail(neoId: string): Observable<TelemetryEnvelope<AsteroidDetailDto>> {
    return this.http.get<TelemetryEnvelope<AsteroidDetailDto>>(
      `/api/v1/asteroids/${encodeURIComponent(neoId)}`
    );
  }

  getSpaceWeather(params?: {
    startDate?: string;
    endDate?: string;
  }): Observable<TelemetryEnvelope<SpaceWeatherEventDto[]>> {
    let httpParams = new HttpParams();
    if (params?.startDate) {
      httpParams = httpParams.set('startDate', params.startDate);
    }
    if (params?.endDate) {
      httpParams = httpParams.set('endDate', params.endDate);
    }
    return this.http.get<TelemetryEnvelope<SpaceWeatherEventDto[]>>('/api/v1/space-weather', {
      params: httpParams,
    });
  }

  getEarthEvents(
    query?: EarthEventsQuery
  ): Observable<TelemetryEnvelope<EonetFeatureCollectionDto>> {
    let httpParams = new HttpParams();
    if (query?.category) {
      httpParams = httpParams.set('category', query.category);
    }
    if (query?.status) {
      httpParams = httpParams.set('status', query.status);
    }
    if (query?.days !== undefined) {
      httpParams = httpParams.set('days', query.days);
    }
    if (query?.bbox) {
      httpParams = httpParams.set('bbox', query.bbox);
    }
    return this.http.get<TelemetryEnvelope<EonetFeatureCollectionDto>>('/api/v1/earth-events', {
      params: httpParams,
    });
  }

  getMarsPhotos(): Observable<TelemetryEnvelope<MarsGalleryDto>> {
    return this.http.get<TelemetryEnvelope<MarsGalleryDto>>('/api/v1/mars/photos');
  }

  getCurrentUser(): Observable<UserProfileDto> {
    return this.http.get<UserProfileDto>('/api/v1/auth/me');
  }

  listWatchlistAsteroids(): Observable<WatchlistAsteroidDto[]> {
    return this.http.get<WatchlistAsteroidDto[]>('/api/v1/watchlist/asteroids');
  }

  addWatchlistAsteroid(
    request: CreateWatchlistAsteroidRequest
  ): Observable<WatchlistAsteroidDto> {
    return this.http.post<WatchlistAsteroidDto>('/api/v1/watchlist/asteroids', request);
  }

  updateWatchlistAsteroid(
    id: string,
    payload: UpdateWatchlistAsteroidRequest
  ): Observable<WatchlistAsteroidDto> {
    return this.http.patch<WatchlistAsteroidDto>(
      `/api/v1/watchlist/asteroids/${encodeURIComponent(id)}`,
      payload
    );
  }

  deleteWatchlistAsteroid(id: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/watchlist/asteroids/${encodeURIComponent(id)}`);
  }

  listWatchedEvents(): Observable<WatchedEventDto[]> {
    return this.http.get<WatchedEventDto[]>('/api/v1/watchlist/events');
  }

  addWatchedEvent(request: CreateWatchedEventRequest): Observable<WatchedEventDto> {
    return this.http.post<WatchedEventDto>('/api/v1/watchlist/events', request);
  }

  deleteWatchedEvent(id: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/watchlist/events/${encodeURIComponent(id)}`);
  }

  getWatchlistAlerts(unacknowledgedOnly = false): Observable<WatchlistAlertInboxDto> {
    const params = new HttpParams().set('unacknowledgedOnly', unacknowledgedOnly);
    return this.http.get<WatchlistAlertInboxDto>('/api/v1/watchlist/alerts', { params });
  }

  acknowledgeAlert(id: string): Observable<WatchlistAlertDto> {
    return this.http.patch<WatchlistAlertDto>(
      `/api/v1/watchlist/alerts/${encodeURIComponent(id)}/acknowledge`,
      {}
    );
  }

  acknowledgeAllAlerts(): Observable<AcknowledgeAllAlertsResponse> {
    return this.http.post<AcknowledgeAllAlertsResponse>(
      '/api/v1/watchlist/alerts/acknowledge-all',
      {}
    );
  }

  deleteAlert(id: string): Observable<void> {
    return this.http.delete<void>(`/api/v1/watchlist/alerts/${encodeURIComponent(id)}`);
  }
}
