-- Russian account PII is stored on the RU server.
-- The foreign users row keeps the id (for bookings, logs, chat) and operational fields.
-- A trigger wipes personal columns whenever data_region = 'ru', so a missed
-- application path cannot leave Russian account data on this database.

ALTER TABLE users ADD COLUMN IF NOT EXISTS data_region VARCHAR(8) NOT NULL DEFAULT 'intl';

ALTER TABLE users ALTER COLUMN email DROP NOT NULL;
ALTER TABLE users ALTER COLUMN password DROP NOT NULL;
ALTER TABLE users ALTER COLUMN "firstName" DROP NOT NULL;
ALTER TABLE users ALTER COLUMN "lastName" DROP NOT NULL;

CREATE INDEX IF NOT EXISTS idx_users_data_region ON users (data_region);

CREATE OR REPLACE FUNCTION users_redact_ru_account_pii()
RETURNS trigger AS $$
BEGIN
  IF NEW.data_region = 'ru' THEN
    NEW.email := NULL;
    NEW.password := NULL;
    NEW."firstName" := NULL;
    NEW."lastName" := NULL;
    NEW.phone := NULL;
    NEW."dateOfBirth" := NULL;
    NEW."avatarUrl" := NULL;
    NEW.diver_profile := NULL;
    NEW.username := NULL;
    NEW.bio := NULL;
    NEW."appleSub" := NULL;
    NEW."googleSub" := NULL;
    NEW."pendingEmail" := NULL;
    NEW."emailChangeCode" := NULL;
    NEW."emailChangeExpires" := NULL;
    NEW."passwordResetCode" := NULL;
    NEW."passwordResetExpires" := NULL;
    NEW."oauthLinkCode" := NULL;
    NEW."oauthLinkExpires" := NULL;
    NEW."oauthLinkProvider" := NULL;
    NEW."oauthLinkSub" := NULL;
    NEW."accountDeleteCode" := NULL;
    NEW."accountDeleteExpires" := NULL;
    NEW."adminTotpSecret" := NULL;
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS users_redact_ru_account_pii ON users;
CREATE TRIGGER users_redact_ru_account_pii
BEFORE INSERT OR UPDATE ON users
FOR EACH ROW EXECUTE FUNCTION users_redact_ru_account_pii();
