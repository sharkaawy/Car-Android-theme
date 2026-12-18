-- For a database made before notices (1.56.0). Run once in the D1 console (or: npx wrangler d1 execute carlink --remote --file=migrate-notices.sql)
-- Customer apps that said they are there (Link), with their push token: the owner sends notices to all of them or to one.
CREATE TABLE IF NOT EXISTS installs (fp TEXT PRIMARY KEY, created INTEGER NOT NULL, last INTEGER NOT NULL, push TEXT NOT NULL DEFAULT '', name TEXT NOT NULL DEFAULT '', device TEXT NOT NULL DEFAULT '', ver TEXT NOT NULL DEFAULT '', ip TEXT NOT NULL DEFAULT '');
CREATE INDEX IF NOT EXISTS installs_last ON installs(last);
CREATE INDEX IF NOT EXISTS installs_ip ON installs(ip, created);
CREATE TABLE IF NOT EXISTS notices (id INTEGER PRIMARY KEY AUTOINCREMENT, created INTEGER NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, target TEXT NOT NULL DEFAULT 'all');
