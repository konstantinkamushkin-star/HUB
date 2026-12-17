-- Applied only on the Russian account database, not on the foreign application database.
CREATE TABLE IF NOT EXISTS ru_account_pii (
  id uuid PRIMARY KEY,
  email varchar(255) NOT NULL UNIQUE,
  username varchar(32) UNIQUE,
  apple_sub varchar(255) UNIQUE,
  google_sub varchar(255) UNIQUE,
  phone varchar(50),
  payload jsonb NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_ru_account_pii_phone ON ru_account_pii (phone);
