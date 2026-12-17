-- Dive buddy matching questionnaires attached to catalog trips.
CREATE TABLE IF NOT EXISTS trip_buddy_profiles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    trip_id UUID NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    certification_level VARCHAR(80),
    total_dives_range VARCHAR(40),
    languages JSONB NOT NULL DEFAULT '[]'::jsonb,
    interests JSONB NOT NULL DEFAULT '[]'::jsonb,
    about TEXT,
    share_room BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT trip_buddy_profiles_trip_user_unique UNIQUE (trip_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_trip_buddy_profiles_trip ON trip_buddy_profiles(trip_id);
CREATE INDEX IF NOT EXISTS idx_trip_buddy_profiles_user ON trip_buddy_profiles(user_id);
