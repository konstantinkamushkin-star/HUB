-- Standalone dive-buddy questionnaires (not tied to a catalog trip).
CREATE TABLE IF NOT EXISTS buddy_search_profiles (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    destination VARCHAR(120),
    date_from DATE,
    date_to DATE,
    certification_level VARCHAR(80),
    total_dives_range VARCHAR(40),
    languages JSONB NOT NULL DEFAULT '[]'::jsonb,
    interests JSONB NOT NULL DEFAULT '[]'::jsonb,
    about TEXT,
    share_room BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_buddy_search_profiles_updated
    ON buddy_search_profiles(updated_at DESC);
