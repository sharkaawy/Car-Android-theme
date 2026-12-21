-- For a database made before 1.76.0. Run once (npx wrangler d1 execute carlink --remote --file=migrate-notice-reads.sql)
-- Which customer app read which notice (gone from that app's list; the owner sees who read it).
CREATE TABLE IF NOT EXISTS notice_reads (notice_id INTEGER NOT NULL, fp TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (notice_id, fp));
