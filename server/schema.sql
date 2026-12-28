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
  file       TEXT NOT NULL DEFAULT '',    -- the signed licence file, which the unit installs by itself on its next online check
  features   TEXT NOT NULL DEFAULT ''     -- extra tools the owner switched on, comma-separated ("live")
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

-- Customer <-> owner chat (phone apps). One chat per customer; a phone is known by a fingerprint
-- (a hash of its ANDROID_ID), so reinstalling the app finds the same chat. Several fingerprints can lead to one chat (after a merge).
CREATE TABLE IF NOT EXISTS chats (
  id      INTEGER PRIMARY KEY AUTOINCREMENT,
  created INTEGER NOT NULL,
  last    INTEGER NOT NULL,                  -- time of the newest message
  name    TEXT NOT NULL DEFAULT '',          -- what the customer calls themself
  device  TEXT NOT NULL DEFAULT '',          -- the screen ID the phone is paired with (when known)
  user    TEXT NOT NULL DEFAULT '',          -- the customer account, when signed in
  info    TEXT NOT NULL DEFAULT '',          -- app version and licence state, sent by the app
  status  TEXT NOT NULL DEFAULT 'open',      -- open | closed | blocked | merged
  into_id INTEGER NOT NULL DEFAULT 0,        -- merged: the chat it went into
  hint    INTEGER NOT NULL DEFAULT 0,        -- another chat that looks like the same customer (same screen ID)
  rev     INTEGER NOT NULL DEFAULT 0,        -- grows on a merge: the app then reloads the whole history
  un_o    INTEGER NOT NULL DEFAULT 0,        -- messages the owner has not read
  un_c    INTEGER NOT NULL DEFAULT 0,        -- messages the customer has not read
  ip      TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS chats_last ON chats(status, last);
CREATE INDEX IF NOT EXISTS chats_device ON chats(device);
CREATE INDEX IF NOT EXISTS chats_ip ON chats(ip, created);
CREATE TABLE IF NOT EXISTS chat_fps (fp TEXT PRIMARY KEY, chat INTEGER NOT NULL, th TEXT NOT NULL, created INTEGER NOT NULL, push TEXT NOT NULL DEFAULT ''); -- push: the app's Firebase token
CREATE INDEX IF NOT EXISTS chat_fps_chat ON chat_fps(chat);
CREATE TABLE IF NOT EXISTS chat_msgs (
  id      INTEGER PRIMARY KEY AUTOINCREMENT,
  chat    INTEGER NOT NULL,
  created INTEGER NOT NULL,
  sender  TEXT NOT NULL,                     -- c = customer, o = owner
  body    TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS chat_msgs_chat ON chat_msgs(chat, id);

-- Customer apps that said they are there (Link), with their push token: the owner sends notices to all of them or to one.
CREATE TABLE IF NOT EXISTS installs (fp TEXT PRIMARY KEY, created INTEGER NOT NULL, last INTEGER NOT NULL, push TEXT NOT NULL DEFAULT '', name TEXT NOT NULL DEFAULT '', device TEXT NOT NULL DEFAULT '', ver TEXT NOT NULL DEFAULT '', ip TEXT NOT NULL DEFAULT '', lock INTEGER NOT NULL DEFAULT 0);
CREATE INDEX IF NOT EXISTS installs_last ON installs(last);
CREATE INDEX IF NOT EXISTS installs_ip ON installs(ip, created);
CREATE TABLE IF NOT EXISTS notices (id INTEGER PRIMARY KEY AUTOINCREMENT, created INTEGER NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, target TEXT NOT NULL DEFAULT 'all');
-- Which customer app read which notice (gone from that app's list; the owner sees who read it).
CREATE TABLE IF NOT EXISTS notice_reads (notice_id INTEGER NOT NULL, fp TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (notice_id, fp));

-- Chat files waiting to be downloaded (the bytes are in KV under "cf:<id>"; size -1 = an upload ticket of the owner).
CREATE TABLE IF NOT EXISTS chat_files (id TEXT PRIMARY KEY, chat INTEGER NOT NULL, sender TEXT NOT NULL, size INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL, expires INTEGER NOT NULL, got INTEGER NOT NULL DEFAULT 0);
CREATE INDEX IF NOT EXISTS chat_files_chat ON chat_files(chat, sender, created);
CREATE INDEX IF NOT EXISTS chat_files_exp ON chat_files(expires);
