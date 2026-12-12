-- For a database made before the website. Run once:
--   npx wrangler d1 execute carlink --remote --file=migrate-orders.sql
CREATE TABLE IF NOT EXISTS orders (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  created  INTEGER NOT NULL,
  name     TEXT NOT NULL,
  phone    TEXT NOT NULL,
  email    TEXT NOT NULL DEFAULT '',
  city     TEXT NOT NULL DEFAULT '',
  plan     TEXT NOT NULL,                 -- a plan id from SITE.plans in worker.js
  part     INTEGER NOT NULL DEFAULT 0,    -- 1 = with the OBD part
  price    REAL NOT NULL,                 -- worked out by the server when the order came in
  currency TEXT NOT NULL DEFAULT 'OMR',
  device   TEXT NOT NULL DEFAULT '',      -- the screen id, if the visitor gave it
  note     TEXT NOT NULL DEFAULT '',
  lang     TEXT NOT NULL DEFAULT 'ar',
  status   TEXT NOT NULL DEFAULT 'new',   -- new | contacted | done | cancelled
  ip       TEXT NOT NULL DEFAULT ''       -- SHA-256 of the visitor's address, only to limit how many orders one visitor can send per hour
);
CREATE INDEX IF NOT EXISTS orders_ip ON orders(ip, created);
