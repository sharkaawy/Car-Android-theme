-- For a database made before customer accounts. Run once:
--   npx wrangler d1 execute carlink --remote --file=migrate-accounts.sql
ALTER TABLE licenses ADD COLUMN user TEXT NOT NULL DEFAULT '';
ALTER TABLE licenses ADD COLUMN file TEXT NOT NULL DEFAULT '';
CREATE TABLE IF NOT EXISTS users (
  user    TEXT PRIMARY KEY,
  pass    TEXT NOT NULL,
  created INTEGER NOT NULL,
  fails   INTEGER NOT NULL DEFAULT 0,
  locked  INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS sessions (
  th   TEXT PRIMARY KEY,
  user TEXT NOT NULL,
  exp  INTEGER NOT NULL
);
