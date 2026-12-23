export interface TelemetryEnvelope<T> {
  data: T;
  source: string;
  fetchedAt: string;
  stale: boolean;
  warnings?: string[];
}

export interface PagedResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ApodDto {
  date: string;
  title: string;
  explanation: string;
  mediaType: string;
  url: string;
  hdUrl: string | null;
  copyright: string;
  serviceVersion: string;
}

export interface AsteroidSummaryDto {
  neoReferenceId: string;
  name: string;
  avgDiameterKm: number;
  missDistanceKm: number;
  lunarDistance: number;
  closeApproachDate: string;
  hazardous: boolean;
}

export interface OrbitalDataDto {
  orbitId: string | null;
  orbitDeterminationDate: string | null;
  firstObservationDate: string | null;
  lastObservationDate: string | null;
  orbitalPeriodDays: string | null;
  eccentricity: string | null;
  inclinationDeg: string | null;
  semiMajorAxisAu: string | null;
  perihelionDistanceAu: string | null;
  aphelionDistanceAu: string | null;
  orbitClassType: string | null;
  orbitClassDescription: string | null;
}

export interface CloseApproachDto {
  closeApproachDate: string;
  closeApproachDateFull: string | null;
  relativeVelocityKmh: number;
  missDistanceKm: number;
  lunarDistance: number;
  orbitingBody: string;
}

export interface AsteroidDetailDto {
  summary: AsteroidSummaryDto;
  orbitalData: OrbitalDataDto;
  closeApproaches: CloseApproachDto[];
}

export type SpaceWeatherType = 'FLR' | 'CME' | 'GST';

export interface SpaceWeatherEventDto {
  id: string;
  type: SpaceWeatherType | string;
  peakTime: string | null;
  endTime: string | null;
  classType: string | null;
  sourceLocation: string | null;
  activeRegionNum: number | null;
  linkedEvents: string[];
  cmeSpeedKms?: number | null;
  cmeHalfAngleDeg?: number | null;
  cmeType?: string | null;
}

export interface EonetGeometryDto {
  type: 'Point' | 'Polygon' | string;
  coordinates: number[] | number[][][];
}

export interface EonetCategoryDto {
  id: string;
  title: string;
}

export interface EonetEventPropertiesDto {
  id: string;
  title: string;
  description: string | null;
  link: string | null;
  closed: string | null;
  status: string;
  date: string | null;
  magnitudeValue: number | null;
  magnitudeUnit: string | null;
  categories: EonetCategoryDto[];
}

export interface EonetFeatureDto {
  type: 'Feature' | string;
  geometry: EonetGeometryDto | null;
  properties: EonetEventPropertiesDto;
}

export interface EonetFeatureCollectionDto {
  type: 'FeatureCollection' | string;
  features: EonetFeatureDto[];
}

export interface EpicImageDto {
  identifier: string;
  caption: string | null;
  image: string;
  date: string;
  imageUrl: string | null;
}

export interface MarsGalleryDto {
  providerStatus: string;
  notice: string;
  epicImages: EpicImageDto[];
}

export interface CreateWatchlistAsteroidRequest {
  neoReferenceId: string;
  asteroidName: string;
  alertThresholdLunarDist: number;
  notifyOnHazardous?: boolean;
}

export interface UpdateWatchlistAsteroidRequest {
  alertThresholdLunarDist?: number;
  notifyOnHazardous?: boolean;
}

export interface WatchlistAsteroidDto {
  id: string;
  neoReferenceId: string;
  asteroidName: string;
  alertThresholdLunarDist: number;
  notifyOnHazardous: boolean;
  createdAt: string;
}

export type AlertType =
  | 'ASTEROID_PROXIMITY'
  | 'ASTEROID_HAZARDOUS'
  | 'EONET_STATUS_CHANGE';

export type AlertSeverity = 'INFO' | 'WARNING' | 'CRITICAL';

export interface WatchlistAlertDto {
  id: string;
  alertType: AlertType;
  severity: AlertSeverity;
  sourceRefId: string;
  title: string;
  message: string;
  observedValue: string | null;
  thresholdValue: string | null;
  acknowledged: boolean;
  createdAt: string;
}

export interface WatchlistAlertInboxDto {
  alerts: WatchlistAlertDto[];
  unacknowledgedCount: number;
}

export interface AcknowledgeAllAlertsResponse {
  updatedCount: number;
}

export interface CreateWatchedEventRequest {
  eonetEventId: string;
  title: string;
  categoryId: string;
  lastSeenStatus: string;
}

export interface WatchedEventDto {
  id: string;
  eonetEventId: string;
  title: string;
  categoryId: string;
  lastSeenStatus: string;
  createdAt: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  email: string;
  password: string;
  displayName: string;
}

export interface AuthResponse {
  token: string;
  userId: string;
  email: string;
  displayName: string;
}

export interface UserProfileDto {
  userId: string;
  email: string;
  displayName: string;
  createdAt: string;
}

export interface AuthUser {
  userId: string;
  email: string;
  displayName: string;
  createdAt?: string;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  timestamp?: string;
  retryAfter?: number | string;
  errors?: Record<string, string>;
}
