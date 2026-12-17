-- For a database made before the chat. Run once:
--   npx wrangler d1 execute carlink --remote --file=migrate-chat.sql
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
