-- For a database made before renewal requests. Run once:
--   npx wrangler d1 execute carlink --remote --file=migrate-renewals.sql
CREATE TABLE IF NOT EXISTS renewals (
  id       INTEGER PRIMARY KEY AUTOINCREMENT,
  created  INTEGER NOT NULL,
  device   TEXT NOT NULL,                 -- the screen asking to renew
  licence  TEXT NOT NULL,                 -- the licence id it holds
  name     TEXT NOT NULL DEFAULT '',
  plan     TEXT NOT NULL,                 -- annual | life
  price    REAL NOT NULL,                 -- worked out by the server
  currency TEXT NOT NULL DEFAULT 'OMR',
  phone    TEXT NOT NULL DEFAULT '',
  note     TEXT NOT NULL DEFAULT '',
  receipt  TEXT NOT NULL,                 -- the payment receipt picture, base64 (JPEG or PNG), kept off the list answers
  status   TEXT NOT NULL DEFAULT 'new',   -- new | approved | rejected
  reply    TEXT NOT NULL DEFAULT '',      -- the owner's note to the customer (shown with a rejection)
  ip       TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS renewals_device ON renewals(device, id);
CREATE INDEX IF NOT EXISTS renewals_ip ON renewals(ip, created);
