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
  ver        INTEGER NOT NULL DEFAULT 0   -- app version code the unit reported
);
CREATE INDEX IF NOT EXISTS licenses_device ON licenses(device);
CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS admin_seen (rid TEXT PRIMARY KEY, ts INTEGER NOT NULL);
