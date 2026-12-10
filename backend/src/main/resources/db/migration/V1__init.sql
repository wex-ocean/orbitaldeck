CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE watchlist_asteroids (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    neo_reference_id VARCHAR(64) NOT NULL,
    asteroid_name VARCHAR(255) NOT NULL,
    alert_threshold_lunar_dist NUMERIC(10, 4) NOT NULL,
    notify_on_hazardous BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_watchlist_asteroids_neo_reference_id
    ON watchlist_asteroids (neo_reference_id);

CREATE INDEX idx_watchlist_asteroids_user_id
    ON watchlist_asteroids (user_id);

CREATE TABLE watched_eonet_events (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    eonet_event_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    category_id VARCHAR(64) NOT NULL,
    last_seen_status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_watched_eonet_events_user_id
    ON watched_eonet_events (user_id);

CREATE INDEX idx_watched_eonet_events_eonet_event_id
    ON watched_eonet_events (eonet_event_id);

CREATE TABLE telemetry_snapshots (
    id UUID PRIMARY KEY,
    source_api VARCHAR(32) NOT NULL,
    snapshot_date DATE NOT NULL,
    payload JSONB NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_telemetry_snapshots_source_date UNIQUE (source_api, snapshot_date)
);
