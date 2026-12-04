-- Run once:  npx wrangler d1 execute carlink --remote --file=schema.sql
CREATE TABLE IF NOT EXISTS licenses (
  id         TEXT PRIMARY KEY,            -- the licence number, made on the owner's phone (also written into the .license file)
  device     TEXT NOT NULL,               -- the unit's id, AB12-CD34-EF56
  name       TEXT NOT NULL DEFAULT '',    -- customer name (only for the owner's list)
  type       TEXT NOT NULL DEFAULT 'open',-- 'open' or 'annual'
  exp        INTEGER NOT NULL DEFAULT 0,  -- end of an annual licence, ms since 1970
  grace      INTEGER NOT NULL DEFAULT -1, -- days of theme left after a revoke/expiry; -1 = the app's default
  status     TEXT NOT NULL DEFAULT 'active', -- 'active' | 'revoked' | 'deleted'
  message    TEXT NOT NULL DEFAULT '',    -- a note shown to the customer on the unit
  created    INTEGER NOT NULL,
  revoked_at INTEGER NOT NULL DEFAULT 0,
  last_seen  INTEGER NOT NULL DEFAULT 0,  -- last time the unit asked
  ver        INTEGER NOT NULL DEFAULT 0,  -- app version code the unit reported
  user       TEXT NOT NULL DEFAULT '',    -- the customer account this licence belongs to ('' = none)
  file       TEXT NOT NULL DEFAULT ''     -- the signed licence file, which the unit installs by itself on its next online check
);
CREATE INDEX IF NOT EXISTS licenses_device ON licenses(device);
CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS admin_seen (rid TEXT PRIMARY KEY, ts INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS users (
  user    TEXT PRIMARY KEY,              -- lower case, 3-24 letters, digits . _ -
  pass    TEXT NOT NULL,                 -- salt:PBKDF2-SHA256 (never the password itself)
  created INTEGER NOT NULL,
  fails   INTEGER NOT NULL DEFAULT 0,    -- wrong passwords in a row
  locked  INTEGER NOT NULL DEFAULT 0     -- no login before this time (ms)
);
CREATE TABLE IF NOT EXISTS sessions (
  th   TEXT PRIMARY KEY,                 -- SHA-256 of the session token
  user TEXT NOT NULL,
  exp  INTEGER NOT NULL
);
