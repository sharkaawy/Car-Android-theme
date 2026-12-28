-- For a database made before 1.87.0. Run once (npx wrangler d1 execute carlink --remote --file=migrate-features.sql)
-- Extra tools the owner switches on per licence, comma-separated ("live" = live readings and the drive recording on the screen).
ALTER TABLE licenses ADD COLUMN features TEXT NOT NULL DEFAULT '';
