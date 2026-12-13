# OrbitalDeck

OrbitalDeck is a full-stack space mission telemetry and exploration observatory built as a monorepo with a **Spring Boot 4** Anti-Corruption Layer (ACL) backend, a **Zoneless Angular 22** mission-control SPA, **PostgreSQL 17** persistence, **Redis 7** caching, and an **Nginx 1.27** same-origin reverse proxy.

## Overview

OrbitalDeck aggregates live NASA Open APIs and Earth observation feeds behind a resilient backend gateway so operators can explore real-time space telemetry without exposing API keys or hitting upstream quota failures:

- **Near-Earth Asteroids (NeoWs)**: 7-day close-approach radar with search debouncing, hazardous filtering, sorting, pagination, Apache ECharts scatter visualization, Keplerian orbital detail drawer, and personal watchlist thresholds.
- **Space Weather Monitor (DONKI)**: Concurrent virtual-thread fan-out across Solar Flares (`FLR`), Coronal Mass Ejections (`CME`), and Geomagnetic Storms (`GST`) with severity classification and linked event chains.
- **Earth Hazards Observatory (EONET v3)**: Interactive dark-canvas Leaflet GeoJSON map rendering live `Point` and `Polygon` natural events (wildfires, severe storms, volcanoes) synced with a watchable event feed.
- **Cosmic Imagery (APOD & Mars Archive Fallback)**: Astronomy Picture of the Day HD/video viewer alongside a Mars Imagery Gateway serving active NASA EPIC full-disc Earth natural imagery under `ARCHIVED_FALLBACK`.
- **Operator Watchlist**: Stateless JWT-protected personal tracking lists for asteroids and EONET hazards stored in PostgreSQL.

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 25 LTS (Virtual Threads enabled), Spring Boot 4.2, Spring WebMVC, Declarative `@HttpExchange` RestClient (`@ImportHttpServices`), Spring Data JPA + Hibernate 7, Flyway, Spring Data Redis, Spring Security 7 (HMAC-SHA256 JWT via JJWT), Springdoc OpenAPI / Swagger UI, Spring Boot Actuator |
| **Resilience** | Resilience4j (`RateLimiter`, `Retry`, `CircuitBreaker`), PostgreSQL `JSONB` `telemetry_snapshots` fallback, RFC 9457 `ProblemDetail` (`application/problem+json`) |
| **Frontend** | Zoneless Angular 22 (`provideZonelessChangeDetection()`, `OnPush`, Signals, `httpResource`, `rxResource`, `linkedSignal`, `debounced`), Apache ECharts (`ngx-echarts`), Leaflet (`leaflet`) |
| **Data & Edge** | PostgreSQL 17 (`postgres:17-alpine`), Redis 7 AOF (`redis:7-alpine`), Nginx 1.27 (`nginx:1.27-alpine`), Docker Compose |
| **Testing** | JUnit 6, Mockito, WireMock 3.13, Testcontainers 2 (PostgreSQL 17 + Redis 7), Vitest |

## Architecture & Resilience Highlights

```text
Browser ──► http://localhost:80 (Nginx 1.27)
              ├── /       ──► Zoneless Angular 22 SPA (/usr/share/nginx/html)
              └── /api/   ──► http://backend:8080/api/ (Spring Boot 4 + Virtual Threads)
                                ├── Redis 7 AOF      (Dataset-specific TTL cache)
                                ├── PostgreSQL 17    (Users, Watchlists, JSONB Snapshots)
                                └── NASA ACL Clients (@HttpExchange + Resilience4j)
                                      ├── nasa group  ──► https://api.nasa.gov (?api_key=...)
                                      └── eonet group ──► https://eonet.gsfc.nasa.gov (unauthenticated)
```

### NASA Anti-Corruption Layer & Group Isolation
- **`nasa` HTTP service group** (`NasaApodClient`, `NasaNeoClient`, `NasaDonkiClient`, `NasaEpicClient`): Protected by `NasaApiClientInterceptor`, which appends `?api_key=${NASA_API_KEY}` to every outbound request and translates `429` (`Retry-After`) into `UpstreamRateLimitException` and `5xx` into `UpstreamServiceException`.
- **`eonet` HTTP service group** (`EonetClient`): Protected by `EonetErrorInterceptor` without injecting `api_key`, keeping EONET v3 calls unauthenticated.
- **Virtual-Thread Fan-Out**: `DonkiService` uses `Executors.newVirtualThreadPerTaskExecutor()` to concurrently fetch `/DONKI/FLR`, `/DONKI/CME`, and `/DONKI/GST` while respecting the shared NASA rate-limit budget.

### Redis Caching TTL Policy

| Cache Name | Dataset | TTL |
| :--- | :--- | :--- |
| `apod-today` | APOD (current date / random count) | `6h` |
| `apod-historical` | APOD (historical dates) | `24h` |
| `neows-feed-active` | NeoWs feed (active/upcoming window) | `4h` |
| `neows-feed-past` | NeoWs feed (past date window) | `24h` |
| `neows-detail` | Single asteroid orbital detail | `24h` |
| `donki` | DONKI space weather (`FLR`/`CME`/`GST`) | `30m` |
| `eonet` | EONET v3 GeoJSON events | `15m` |
| `epic` | NASA EPIC natural imagery | `6h` |

### Resilience4j + PostgreSQL Snapshot Fallback
- **Rate Limiting**: `20` requests/minute (`nasaApi`) on outbound `api.nasa.gov` calls.
- **Retry**: Up to `3` attempts (`500ms` wait) for transient `5xx` and network errors only — explicitly excluding `429`, `404`, and `410`.
- **Circuit Breakers & Fallback**: Per-integration circuit breakers (`apod`, `neows`, `donki`, `epic`, `eonet`) fall back to the latest PostgreSQL `telemetry_snapshots` (`JSONB`) row and flag `TelemetryEnvelope.stale = true` in the response (surfacing a `STALE SNAPSHOT` indicator in the HUD). When no snapshot exists, `GlobalExceptionHandler` returns RFC 9457 `503 ProblemDetail` with `Retry-After` headers.
- **Scheduled Snapshot Refresh**: `TelemetrySnapshotScheduler` periodically refreshes `NEOWS`, `DONKI`, and `EONET` snapshots in PostgreSQL.

### Mars Imagery Port (`ARCHIVED_FALLBACK`)
- `MarsImageryGateway` decouples the `/api/v1/mars/photos` contract from the underlying provider via `APP_MARS_PROVIDER`.
- The default `FallbackMarsImageryGateway` (`fallback`) reports `providerStatus: "ARCHIVED_FALLBACK"` with a deprecation notice for NASA's archived Mars Rover Photos API and serves active NASA EPIC Earth natural imagery.

## Quick Start

### 1. Configure Environment

PowerShell:
```powershell
Copy-Item .env.example .env
```

Bash / zsh:
```bash
cp .env.example .env
```

Update `JWT_SECRET` (256-bit Base64 secret) and `NASA_API_KEY` (defaults to `DEMO_KEY`) in `.env`.

### 2. Run the Full Stack with Docker Compose

```bash
docker compose up --build -d
```

Verify all 4 services (`postgres`, `redis`, `backend`, `nginx`) are healthy:

```bash
docker compose ps
```

- **OrbitalDeck Web UI**: http://localhost
- **Swagger UI / OpenAPI**: http://localhost:8080/swagger-ui.html
- **Backend Health**: http://localhost:8080/actuator/health

### 3. Local Development & Verification

Start PostgreSQL and Redis only:

```bash
docker compose up -d postgres redis
```

Run backend tests (unit, WireMock ACL, and Testcontainers integration suite when Docker is running) and frontend build:

```bash
# Backend (from backend/)
./mvnw test

# Frontend (from frontend/)
npm install
npm start       # Dev server on http://localhost:4200 with /api proxy to :8080
npm run build   # Production bundle
```

## Environment Variables

| Variable | Default | Required | Description |
| :--- | :--- | :--- | :--- |
| `NASA_API_KEY` | `DEMO_KEY` | Yes | NASA Open API key appended to `api.nasa.gov` requests |
| `POSTGRES_DB` | `orbitaldeck` | Yes | PostgreSQL database name |
| `POSTGRES_USER` | `orbital` | Yes | PostgreSQL username |
| `POSTGRES_PASSWORD` | `changeme` | Yes | PostgreSQL password |
| `REDIS_HOST` | `redis` | Yes | Redis hostname (`localhost` for host-run backend) |
| `REDIS_PORT` | `6379` | Yes | Redis port |
| `JWT_SECRET` | `replace-with-256-bit-base64-secret-key` | Yes | HMAC-SHA256 signing key for operator JWTs |
| `APP_MARS_PROVIDER` | `fallback` | No | Mars imagery adapter (`fallback` serves EPIC imagery) |
| `JWT_EXPIRATION_MS` | `86400000` | No | JWT lifetime in milliseconds (`24h`) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | No | Allowed dev CORS origins |
| `APP_SCHEDULING_ENABLED` | `true` | No | Enables scheduled PostgreSQL snapshot refresh |

## API Endpoints Overview

| Method & Path | Auth | Description |
| :--- | :--- | :--- |
| `POST /api/v1/auth/register` | Public | Register operator account and issue JWT |
| `POST /api/v1/auth/login` | Public | Authenticate operator credentials and issue JWT |
| `GET /api/v1/apod` | Public | APOD lookup (`date` or `count`, mutually exclusive) |
| `GET /api/v1/asteroids/feed` | Public | Paginated NeoWs feed (max 7-day range, `hazardousOnly`, `sortBy`, `sortDir`) |
| `GET /api/v1/asteroids/{neoId}` | Public | Single asteroid orbital parameters and close approaches |
| `GET /api/v1/space-weather` | Public | Normalized DONKI `FLR`, `CME`, and `GST` timeline |
| `GET /api/v1/earth-events` | Public | EONET v3 GeoJSON `FeatureCollection` (`category`, `status`, `days`, `bbox`) |
| `GET /api/v1/mars/photos` | Public | Mars gateway (`ARCHIVED_FALLBACK` notice + NASA EPIC imagery) |
| `GET / POST / DELETE /api/v1/watchlist/asteroids` | Bearer JWT | Operator asteroid watchlist CRUD (`userId`-scoped) |
| `GET / POST / DELETE /api/v1/watchlist/events` | Bearer JWT | Operator watched EONET hazard events CRUD (`userId`-scoped) |
| `GET /swagger-ui.html`, `/v3/api-docs`, `/actuator/health` | Public | OpenAPI 3 specification and liveness/readiness health |

## Official UI Design Tokens

| Category | Token Name | CSS Variable | Hex |
| :--- | :--- | :--- | :--- |
| **Canvas & Surfaces** | Deep Space Obsidian | `--od-bg-canvas` | `#070913` |
| **Canvas & Surfaces** | Cosmic Dark Purple (Primary Surface) | `--od-surface-primary` | `#160E2E` |
| **Canvas & Surfaces** | Cosmic Dark Purple (Elevated Surface) | `--od-surface-elevated` | `#26174D` |
| **Primary Theme** | NASA Mission Blue | `--od-theme-primary` | `#0B3D91` |
| **Primary Theme** | Nebula Violet | `--od-theme-secondary` | `#5B21B6` |
| **Telemetry Accents** | Ion Cyan | `--od-accent-cyan` | `#38BDF8` |
| **Telemetry Accents** | Solar Amber | `--od-accent-amber` | `#F59E0B` |
| **Telemetry Accents** | NASA Alert Red | `--od-accent-red` | `#FC3D21` |

```css
:root {
  /* Canvas & Surfaces */
  --od-bg-canvas: #070913;
  --od-surface-primary: #160E2E;
  --od-surface-elevated: #26174D;

  /* Primary Theme */
  --od-theme-primary: #0B3D91;
  --od-theme-secondary: #5B21B6;

  /* Telemetry Accents */
  --od-accent-cyan: #38BDF8;
  --od-accent-amber: #F59E0B;
  --od-accent-red: #FC3D21;
}
```
