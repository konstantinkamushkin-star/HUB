-- Provenance and dive-site sketch maps for the worldwide catalog.
-- latitude/longitude stay generated from location; these columns are optional.

ALTER TABLE dive_sites
    ADD COLUMN IF NOT EXISTS source VARCHAR(64),
    ADD COLUMN IF NOT EXISTS external_id VARCHAR(160),
    ADD COLUMN IF NOT EXISTS source_url TEXT,
    ADD COLUMN IF NOT EXISTS dive_map_url TEXT,
    ADD COLUMN IF NOT EXISTS dive_map_attribution TEXT,
    ADD COLUMN IF NOT EXISTS data_attribution TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS idx_dive_sites_source_external
    ON dive_sites (source, external_id)
    WHERE source IS NOT NULL
      AND external_id IS NOT NULL
      AND deleted_at IS NULL;
