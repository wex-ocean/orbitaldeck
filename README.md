# OrbitalDeck

OrbitalDeck is a full-stack space mission telemetry and exploration platform built as a monorepo with a **Spring Boot 4** backend, a **Zoneless Angular 22** frontend, **PostgreSQL 17** persistent storage, **Redis 7** caching, and an **Nginx 1.27** same-origin reverse proxy.

## Architecture Summary

- **Frontend (`frontend/`)**: Zoneless Angular 22 SPA served statically from `/usr/share/nginx/html` with HTML5 history fallback (`try_files $uri $uri/ /index.html;`).
- **Backend (`backend/`)**: Spring Boot 4 REST API exposed internally on port `8080` under `/api/`, integrating with NASA Open APIs, JWT authentication, PostgreSQL, and Redis.
- **Database (`postgres`)**: PostgreSQL 17 (`postgres:17-alpine`) persisted via the `pgdata` Docker volume.
- **Cache (`redis`)**: Redis 7 (`redis:7-alpine`) with Append-Only File (`--appendonly yes`) persistence on `redisdata`.
- **Reverse Proxy (`nginx`)**: Nginx 1.27 (`nginx:1.27-alpine`) serves the Angular SPA and reverse-proxies `/api/` to `http://backend:8080/api/` with standard `Host` and `X-Forwarded-*` headers to keep browser traffic same-origin and eliminate CORS preflight requests.

```text
Browser ──► http://localhost:80 (Nginx 1.27)
              ├── /       ──► Angular 22 SPA (/usr/share/nginx/html)
              └── /api/   ──► http://backend:8080/api/ (Spring Boot 4)
                                ├── PostgreSQL 17 (postgres:5432, pgdata)
                                └── Redis 7 AOF   (redis:6379, redisdata)
```

### Repository Layout

```text
.
├── backend/              # Spring Boot 4 API service
├── frontend/             # Zoneless Angular 22 SPA
├── nginx/
│   └── default.conf      # SPA static serving + /api/ reverse proxy
├── .env.example          # Environment variable template
├── .gitignore            # Git exclusions (.env, target/, node_modules/, dist/, .angular/, IDEs)
├── docker-compose.yml    # Multi-service orchestration on orbitaldeck-net
└── README.md             # Project documentation & UI design tokens
```

## Local Run Commands

### 1. Create `.env` from the template

PowerShell:
```powershell
Copy-Item .env.example .env
```

Bash / zsh:
```bash
cp .env.example .env
```

### 2. Run Infrastructure Services Only (Local Backend/Frontend Dev)

Start PostgreSQL and Redis while running the Spring Boot and Angular apps directly on your host:

```bash
docker compose up -d postgres redis
```

Once `backend/` and `frontend/` are scaffolded:

```bash
# Backend (from backend/)
./mvnw spring-boot:run

# Frontend (from frontend/)
npm install
npm start
```

### 3. Run the Full Stack with Docker Compose

```bash
# Build and start all services in the background
docker compose up --build -d

# Check container and healthcheck status
docker compose ps

# Follow logs across services
docker compose logs -f

# Stop and remove containers (preserves pgdata and redisdata volumes)
docker compose down
```

## Official UI Design Tokens

All frontend styles and components in `frontend/` must enforce the official OrbitalDeck design palette:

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
