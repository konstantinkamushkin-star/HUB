-- Run once on existing DBs (TypeORM synchronize may add this automatically).
ALTER TABLE user_notifications
  ADD COLUMN IF NOT EXISTS actor_avatar_url TEXT NULL;
