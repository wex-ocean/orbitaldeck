CREATE TABLE watchlist_alerts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    alert_type VARCHAR(32) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    source_ref_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    observed_value VARCHAR(128),
    threshold_value VARCHAR(128),
    dedupe_key VARCHAR(255) NOT NULL,
    acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_watchlist_alerts_user_dedupe UNIQUE (user_id, dedupe_key)
);

CREATE INDEX idx_watchlist_alerts_inbox
    ON watchlist_alerts (user_id, acknowledged, created_at DESC);
