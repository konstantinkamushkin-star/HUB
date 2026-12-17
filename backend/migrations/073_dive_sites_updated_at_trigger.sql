-- dive_sites.updated_at is snake_case. The shared trigger wrote NEW."updatedAt"
-- and aborted any real UPDATE, including dive-map backfill.
CREATE OR REPLACE FUNCTION public.set_dive_sites_updated_at()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    NEW.updated_at = CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS dive_site_updated_at_trigger ON dive_sites;
CREATE TRIGGER dive_site_updated_at_trigger
    BEFORE UPDATE ON dive_sites
    FOR EACH ROW
    EXECUTE FUNCTION public.set_dive_sites_updated_at();
