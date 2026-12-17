-- Migration: courses.max_participants (seat limit for enrollment)
-- Version: 52.0
-- Date: 2026-08-25

ALTER TABLE courses
  ADD COLUMN IF NOT EXISTS max_participants INTEGER NOT NULL DEFAULT 8
  CHECK (max_participants >= 1 AND max_participants <= 100);

COMMENT ON COLUMN courses.max_participants IS
  'Maximum seats per enrollment booking (set when creating/editing the course)';
