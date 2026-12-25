# OrbitalDeck

OrbitalDeck is a full-stack space mission telemetry and observation platform built as a monorepo with a **Spring Boot 4** Anti-Corruption Layer (ACL) backend, a **Zoneless Angular 22** observatory SPA, **PostgreSQL 17** persistence, **Redis 7** caching, and an **Nginx 1.27** same-origin reverse proxy.

[![Live Demo](https://img.shields.io/badge/Live_Demo-devganesh.online-2563EB?style=for-the-badge&logo=googlechrome&logoColor=white)](https://devganesh.online)
[![Spring Boot 4](https://img.shields.io/badge/Spring_Boot_4-Java_25-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Angular 22](https://img.shields.io/badge/Angular_22-Zoneless_%2B_Signals-DD0031?style=flat-square&logo=angular&logoColor=white)](https://angular.dev)
[![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-4169E1?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org)
[![Redis 7](https://img.shields.io/badge/Redis-7-DC382D?style=flat-square&logo=redis&logoColor=white)](https://redis.io)
[![Docker Compose](https://img.shields.io/badge/Docker_Compose-Multi--Container-2496ED?style=flat-square&logo=docker&logoColor=white)](https://docs.docker.com/compose/)
[![Nginx](https://img.shields.io/badge/Nginx-1.27-009639?style=flat-square&logo=nginx&logoColor=white)](https://nginx.org)
[![AWS EC2](https://img.shields.io/badge/AWS-EC2-FF9900?style=flat-square&logo=amazonwebservices&logoColor=white)](https://aws.amazon.com/ec2/)

> **Live Demo:** [https://devganesh.online](https://devganesh.online) — Deployed live with HTTPS via Let's Encrypt and real-time NASA telemetry (`NeoWs`, `DONKI`, `EONET v3`, and `APOD` / `EPIC` fallback).

## Overview

OrbitalDeck unifies live NASA and Earth observation feeds behind a resilient backend gateway so users can inspect space telemetry without exposing API keys to the browser or cascading upstream quota failures:

- **Near-Earth Asteroids (NeoWs)**: 7-day close-approach radar with debounced search, hazardous filtering, sorting, pagination, interactive scatter visualization (`ngx-echarts`), right-side floating Keplerian detail overlay drawer (`Upcoming` / `All` close approaches), and watchlist alert tracking.
- **Space Weather Monitor (DONKI)**: Concurrent virtual-thread fan-out across Solar Flares (`FLR`), Coronal Mass Ejections (`CME`), and Geomagnetic Storms (`GST`) via NASA CCMC's direct keyless API, with quiet-sun status notes, a `"May 2024 Storm"` preset (`2024-05-01` → `2024-05-15`), partial-failure warnings, and linked event chains.
- **Earth Hazards Observatory (EONET v3)**: Dark-canvas **Leaflet** map on **Esri World Dark Gray Canvas** tiles rendering deduplicated GeoJSON tracks (`Point`, `Polygon`, and historical trajectory polylines), clickable category legend, synced marker-to-card selection, and event watching.
- **Cosmic Imagery (APOD & EPIC Earth Player)**: Astronomy Picture of the Day powered by `science.nasa.gov`'s keyless `wp-v2/apod-basic` API (`hdurl` image promotion + HTML stripping) with a 6-card **Recent Cosmic Archive**, paired with an interactive **DSCOVR/EPIC 24h Earth rotation player** under `ARCHIVED_FALLBACK`.
- **Operator Watchlist & Zero-Quota Alerts Inbox**: Stateless JWT authentication (`GET /api/v1/auth/me` startup session validation + per-IP sliding-window brute-force rate limiting returning RFC 9457 `429`), asteroid threshold editing (`PATCH`), a zero-quota background `WatchlistAlertEvaluator`, unread sidebar counter badge, and severity-tiered Alerts Inbox (`CRITICAL`, `WARNING`, `INFO`).

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 25 LTS (Virtual Threads enabled), Spring Boot 4.2, Spring WebMVC, Declarative `@HttpExchange` RestClient (`@ImportHttpServices`), Spring Data JPA + Hibernate 7 (`ddl-auto: validate`), Flyway (`V1__init.sql`, `V2__alerts.sql`), Spring Data Redis, Spring Security 7 (HMAC-SHA256 JWT via JJWT 0.12.6), Springdoc OpenAPI 3.2, Spring Boot Actuator |
| **Resilience** | Resilience4j 2.4 (`RateLimiter`, `Retry`, `CircuitBreaker` with `429` excluded from breaker tripping), PostgreSQL `JSONB` `telemetry_snapshots` fallback, UTF-8 RFC 9457 `ProblemDetail` (`application/problem+json;charset=UTF-8`) |
| **Frontend** | Zoneless Angular 22 (`provideZonelessChangeDetection()`, `OnPush`, Signals, `httpResource`, `rxResource`, `linkedSignal`, `withViewTransitions`), Apache ECharts (`ngx-echarts`), Leaflet (`leaflet`) |
| **Data & Edge** | PostgreSQL 17 (`postgres:17-alpine`), Redis 7 AOF (`redis:7-alpine`), Nginx 1.27 (`nginx:1.27-alpine`), Docker Compose (local + `docker-compose.prod.yml` overlay) |
| **Testing & CI** | JUnit, Mockito, WireMock 3.13, Testcontainers 2 (PostgreSQL 17 + Redis 7), Vitest 5, GitHub Actions CI |

## Architecture & Upstream Integrations

```text
Browser ──► http://localhost:80 (Nginx 1.27)
              ├── /       ──► Zoneless Angular 22 SPA (/usr/share/nginx/html)
              └── /api/   ──► http://backend:8080/api/ (Spring Boot 4 + Virtual Threads)
                                ├── Redis 7 AOF       (Dataset-specific TTL cache)
                                ├── PostgreSQL 17     (Users, Watchlists, Alerts, JSONB Snapshots)
                                │     └── WatchlistAlertEvaluator (zero-quota snapshot evaluation)
                                └── Isolated @HttpExchange Client Groups + Resilience4j
                                      ├── nasa  ──► https://api.nasa.gov (?api_key=...)
                                      ├── donki ──► https://ccmc.gsfc.nasa.gov/DONKI-API/get (keyless)
                                      ├── apod  ──► https://science.nasa.gov/wp-json/wp/v2 (keyless)
                                      └── eonet ──► https://eonet.gsfc.nasa.gov (keyless)
```

### Upstream Provider Matrix

| Integration | Client Group | Base URL | Auth | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **NeoWs Asteroids** | `nasa` | `https://api.nasa.gov` | `?api_key=` | Feeds + orbital details (`NasaApiClientInterceptor`) |
| **EPIC Earth Fallback** | `nasa` | `https://api.nasa.gov` | `?api_key=` | Served behind `MarsImageryGateway` (`ARCHIVED_FALLBACK`) |
| **DONKI Space Weather** | `donki` | `https://ccmc.gsfc.nasa.gov/DONKI-API/get` | Keyless | Concurrent virtual-thread fan-out (`FLR`, `CME`, `GST`) |
| **APOD Imagery** | `apod` | `https://science.nasa.gov/wp-json/wp/v2` | Keyless | `/apod-basic` with `hdurl` image guard + HTML stripping |
| **EONET v3 Hazards** | `eonet` | `https://eonet.gsfc.nasa.gov` | Keyless | GeoJSON `FeatureCollection`; unfiltered snapshots preserved for alerts |
| **Map Basemap Tiles** | Browser | `server.arcgisonline.com` | Keyless | Esri World Dark Gray Canvas + Reference labels |

### Redis Caching TTL Policy

| Cache Name | Dataset | TTL |
| :--- | :--- | :--- |
| `apod-today` | APOD (current date / archive count) | `6h` |
| `apod-historical` | APOD (historical dates) | `24h` |
| `neows-feed-active` | NeoWs feed (active/upcoming window) | `4h` |
| `neows-feed-past` | NeoWs feed (past date window) | `24h` |
| `neows-detail` | Single asteroid orbital detail | `24h` |
| `donki` | DONKI space weather (`FLR`/`CME`/`GST`) | `30m` |
| `eonet` | EONET v3 GeoJSON events | `15m` |
| `epic` | NASA EPIC natural imagery | `6h` |

### Database Schema, Zero-Quota Alerts & Resilience
- **Flyway Migrations**:
  - `V1__init.sql`: `app_users`, `watchlist_asteroids`, `watched_eonet_events`, `telemetry_snapshots` (`JSONB` unique per `(source_api, snapshot_date)`).
  - `V2__alerts.sql`: `watchlist_alerts` with unique `(user_id, dedupe_key)` and inbox index `(user_id, acknowledged, created_at DESC)`.
- **Zero-Quota `WatchlistAlertEvaluator`**: Triggered by `TelemetrySnapshotScheduler` after refreshing `NEOWS` and unfiltered `EONET` snapshots. Evaluates asteroid proximity (`WARNING`, or `CRITICAL` at `<= 1.0 LD`), hazardous flags (`CRITICAL`), and EONET `open`/`closed` transitions (`INFO`/`WARNING`) strictly against persisted PostgreSQL snapshots—consuming **zero** extra NASA API calls.
- **Fault Tolerance**:
  - `RateLimiter` (`nasaApi`): `20` requests/minute on outbound `api.nasa.gov` calls.
  - `Retry`: up to `3` attempts (`500ms` wait) on transient `5xx`/network errors only.
  - `CircuitBreaker`: `UpstreamRateLimitException` and HTTP `429` are explicitly **excluded** from circuit-breaker failure counts so quota errors fall back to snapshots (`stale: true`) or return `503 ProblemDetail` with `Retry-After` without tripping the breaker open.
- **Auth Hardening**:
  - `GET /api/v1/auth/me` validates active JWT sessions against PostgreSQL; the frontend clears stale `401` sessions silently on startup.
  - Per-IP sliding-window `AuthRateLimitFilter` protects `POST /api/v1/auth/login` and `/register`, returning UTF-8 RFC 9457 `429 Too Many Requests` with `Retry-After` (default: `10` requests / `60s`).

## Quick Start (Local Docker Compose)

### 1. Configure Environment

```powershell
# PowerShell
Copy-Item .env.example .env
```

```bash
# Bash / zsh
cp .env.example .env
```

Set a strong 256-bit Base64 `JWT_SECRET`, a strong `POSTGRES_PASSWORD`, and your `NASA_API_KEY` (defaults to `DEMO_KEY` for quick trials, though a free key from https://api.nasa.gov is strongly recommended for NeoWs/EPIC).

### 2. Start the Stack

```bash
docker compose up --build -d
docker compose ps
```

Local ports bind to `127.0.0.1` for `postgres` (`${POSTGRES_HOST_PORT:-5432}` — set `POSTGRES_HOST_PORT=5433` if a local PostgreSQL service already occupies `5432`), `redis` (`6379`), and `backend` (`8080`), while `nginx` serves the full app on port `80`:

- **OrbitalDeck Web UI**: http://localhost
- **Swagger UI / OpenAPI**: http://127.0.0.1:8080/swagger-ui.html (enabled in local dev, disabled in `prod`)
- **Backend Health**: http://127.0.0.1:8080/actuator/health

## Local Development & Automated Testing

Start PostgreSQL and Redis only when developing directly on the host:

```bash
docker compose up -d postgres redis
```

```bash
# Backend (from backend/) — runs 43 tests (unit, WireMock ACL, Testcontainers PG17 + Redis 7)
./mvnw -B test          # Linux / macOS
.\mvnw.cmd -B test      # Windows PowerShell

# Frontend (from frontend/)
npm ci
npm start               # Dev server on http://localhost:4200 with /api proxy to :8080
npm run build           # Production bundle
npx ng test --watch=false   # Runs 11 Vitest unit tests
```

### Continuous Integration (`.github/workflows/ci.yml`)
Every push to `main` and every pull request runs 3 parallel jobs on `ubuntu-latest`:
1. **`backend-test`**: Java 25 (`temurin`) + Maven cache running `./mvnw -B test` (unit, WireMock, and Testcontainers).
2. **`frontend-ci`**: Node 22 + npm cache running `npm ci`, `npm run build`, and `npx ng test --watch=false`.
3. **`compose-validate`**: Validates both `docker-compose.yml` and the `docker-compose.prod.yml` overlay syntax.

## Production Deployment

OrbitalDeck is deployed in production at **[https://devganesh.online](https://devganesh.online)**:

- **Host:** AWS EC2 (Ubuntu, 2 GB RAM with 2 GB swap) running the containerized stack via `docker-compose.yml` + `docker-compose.prod.yml`.
- **Reverse Proxy & SSL:** Nginx serving the Angular 22 production build and reverse-proxying `/api/` to Spring Boot, with HTTPS terminated via Let's Encrypt (Certbot) and HTTP → HTTPS redirect on `https://devganesh.online`.
- **Security & Quota Protection:** Server-side `NASA_API_KEY` injection, Redis TTL caching, Resilience4j rate limiting/retry/circuit breaker, and PostgreSQL `JSONB` snapshot fallbacks.
- **Memory Tuning:** Container memory limits configured in `docker-compose.prod.yml` (PostgreSQL `384m`, Redis `192m`, Backend `768m` with `-Xms256m -Xmx512m`, Nginx `128m`).

The `docker-compose.prod.yml` overlay activates the `prod` Spring profile (`SPRINGDOC_ENABLED=false`, quiet security/SQL logs, `show-details: never` on health), drops host port publishing for `postgres`, `redis`, and `backend` (`ports: !reset []`), enforces `restart: unless-stopped`, and caps memory cleanly for a 2 GB RAM VM:

| Service | `mem_limit` | Host Ports in Prod | Notes |
| :--- | :--- | :--- | :--- |
| `postgres` | `384m` | None (internal network) | Persistent `pgdata` volume |
| `redis` | `192m` | None (internal network) | `--appendonly yes --maxmemory 128mb --maxmemory-policy allkeys-lru` |
| `backend` | `768m` | None (internal network) | `SPRING_PROFILES_ACTIVE=prod`, `-Xms256m -Xmx512m` |
| `nginx` | `128m` | `80:80` | Reverse-proxies `/api/` to `backend:8080` |

### AWS Security Group Ports
- `22/tcp`: SSH (restrict to your IP)
- `80/tcp`: HTTP (redirect to HTTPS when TLS is configured)
- `443/tcp`: HTTPS (terminate TLS with Certbot/Caddy/ALB in front of Nginx)

### Production `.env` Checklist & Launch
1. Set a unique `POSTGRES_PASSWORD`, a cryptographically random 256-bit Base64 `JWT_SECRET`, and a personal `NASA_API_KEY`.
2. Set `CORS_ALLOWED_ORIGINS` to your production origin (for example, `https://devganesh.online`) and keep `SPRINGDOC_ENABLED=false` (already defaulted by `prod`).
3. Deploy:

```bash
docker compose -f docker-compose.yml -f docker-compose.prod.yml up --build -d
docker compose ps
```

## Environment Variables

| Variable | Default | Required | Description |
| :--- | :--- | :--- | :--- |
| `NASA_API_KEY` | `DEMO_KEY` | Yes | NASA Open API key for `api.nasa.gov` (NeoWs & EPIC) |
| `POSTGRES_DB` | `orbitaldeck` | Yes | PostgreSQL database name |
| `POSTGRES_USER` | `orbital` | Yes | PostgreSQL username |
| `POSTGRES_PASSWORD` | `changeme` | Yes | PostgreSQL password (override in prod) |
| `POSTGRES_HOST_PORT` | `5432` | No | Local loopback port for Postgres container (e.g., `5433` if host Postgres uses `5432`) |
| `REDIS_HOST` | `redis` | Yes | Redis hostname (`localhost` for host-run backend) |
| `REDIS_PORT` | `6379` | Yes | Redis port |
| `JWT_SECRET` | placeholder | Yes | HMAC-SHA256 signing key (256-bit Base64 in prod) |
| `APP_MARS_PROVIDER` | `fallback` | No | Mars imagery adapter (`fallback` serves EPIC imagery) |
| `JWT_EXPIRATION_MS` | `86400000` | No | JWT lifetime in milliseconds (`24h`) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | No | Allowed CORS origins |
| `APP_AUTH_RATE_LIMIT_ENABLED` | `true` | No | Enables per-IP auth brute-force protection |
| `APP_AUTH_RATE_LIMIT_MAX_REQUESTS` | `10` | No | Max `POST /auth/login` or `/register` requests per window |
| `APP_AUTH_RATE_LIMIT_WINDOW_SECONDS` | `60` | No | Sliding window duration in seconds |
| `APP_SCHEDULING_ENABLED` | `true` | No | Enables scheduled snapshot refresh |
| `APP_SCHEDULING_ALERTS_ENABLED` | `true` | No | Runs `WatchlistAlertEvaluator` after snapshot refresh |
| `SPRING_PROFILES_ACTIVE` | empty (`prod` in overlay) | No | Active Spring profile (`prod` disables Swagger by default) |
| `SPRINGDOC_ENABLED` | `true` (`false` in `prod`) | No | Toggles `/swagger-ui.html` and `/v3/api-docs` |
| `JAVA_TOOL_OPTIONS` | `-XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 ...` | No | Container JVM flags (`-Xms256m -Xmx512m` in prod overlay) |

## API Endpoints Overview

| Method & Path | Auth | Description |
| :--- | :--- | :--- |
| `POST /api/v1/auth/register` | Public (rate-limited) | Register operator account and issue JWT |
| `POST /api/v1/auth/login` | Public (rate-limited) | Authenticate credentials and issue JWT |
| `GET /api/v1/auth/me` | Bearer JWT | Return current authenticated `UserProfileDto` (`401` if invalid) |
| `GET /api/v1/apod` | Public | APOD lookup via `apod-basic` (`date` or `count`, mutually exclusive) |
| `GET /api/v1/asteroids/feed` | Public | Paginated NeoWs feed (max 7-day span, `hazardousOnly`, `sortBy`, `sortDir`) |
| `GET /api/v1/asteroids/{neoId}` | Public | Single asteroid Keplerian orbital elements and close approaches |
| `GET /api/v1/space-weather` | Public | Normalized DONKI `FLR`, `CME`, and `GST` timeline (with partial warnings) |
| `GET /api/v1/earth-events` | Public | EONET v3 GeoJSON `FeatureCollection` (`category`, `status`, `days`, `bbox`) |
| `GET /api/v1/mars/photos` | Public | Mars gateway (`ARCHIVED_FALLBACK` notice + NASA EPIC imagery) |
| `GET / POST / DELETE /api/v1/watchlist/asteroids` | Bearer JWT | Asteroid watchlist CRUD (`userId`-scoped) |
| `PATCH /api/v1/watchlist/asteroids/{id}` | Bearer JWT | Update `alertThresholdLunarDist` and/or `notifyOnHazardous` (`userId`-scoped) |
| `GET / POST / DELETE /api/v1/watchlist/events` | Bearer JWT | Watched EONET hazard events CRUD (`userId`-scoped) |
| `GET /api/v1/watchlist/alerts` | Bearer JWT | Alerts inbox (`?unacknowledgedOnly=false`, includes `unacknowledgedCount`) |
| `PATCH /api/v1/watchlist/alerts/{id}/acknowledge` | Bearer JWT | Mark a single alert read (`userId`-scoped) |
| `POST /api/v1/watchlist/alerts/acknowledge-all` | Bearer JWT | Mark all unread alerts read (`{ "updatedCount": n }`) |
| `DELETE /api/v1/watchlist/alerts/{id}` | Bearer JWT | Delete an alert (`204 No Content`, `userId`-scoped) |
| `GET /actuator/health`, `/actuator/info` | Public | Liveness/readiness probes and service info |
| `GET /swagger-ui.html`, `/v3/api-docs` | Public (dev only) | OpenAPI 3 documentation (disabled by default in `prod`) |

## Official UI Design Tokens (Obsidian & Electric Indigo-Blue)

| Category | Token Name | CSS Variable | Value |
| :--- | :--- | :--- | :--- |
| **Canvas & Surfaces** | Obsidian Canvas | `--bg-canvas` | `#04040a` |
| **Canvas & Surfaces** | Sidebar Rail | `--bg-sidebar` | `#070710` |
| **Canvas & Surfaces** | Primary Surface | `--bg-surface` | `#0b0b15` |
| **Canvas & Surfaces** | Elevated Surface | `--bg-elevated` | `#121222` |
| **Canvas & Surfaces** | Sunken Input | `--bg-input` | `#06060c` |
| **Primary Accents** | Electric Blue | `--accent-blue` | `#2563eb` |
| **Primary Accents** | Sky / Telemetry Readout | `--accent-sky` | `#38bdf8` |
| **Primary Accents** | Indigo Focus / Active | `--accent-indigo` | `#6366f1` |
| **Primary Accents** | Violet Secondary | `--accent-violet` | `#7c3aed` |
| **Typography** | Primary / Body / Muted | `--text-primary` / `--text-body` / `--text-muted` | `#f8fafc` / `#e2e8f0` / `#94a3b8` |
| **Semantic Status** | Hazard / Warning / Nominal | `--status-hazard` / `--status-warning` / `--status-nominal` | `#f43f5e` / `#f59e0b` / `#10b981` |

```css
:root {
  /* Obsidian Canvas & Surfaces */
  --bg-canvas: #04040a;
  --bg-sidebar: #070710;
  --bg-surface: #0b0b15;
  --bg-elevated: #121222;
  --bg-input: #06060c;

  /* Electric Blue & Indigo Accents */
  --accent-blue: #2563eb;
  --accent-sky: #38bdf8;
  --accent-indigo: #6366f1;
  --accent-violet: #7c3aed;

  /* Semantic Telemetry Accents */
  --status-hazard: #f43f5e;
  --status-warning: #f59e0b;
  --status-nominal: #10b981;
}
```
