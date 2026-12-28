-- For a database made before 1.87.0. Run once (npx wrangler d1 execute carlink --remote --file=migrate-features.sql)
-- Each licence's own choice of the extra tools, comma-separated: "live" / "rec" = on, "-live" / "-rec" = off, none = as the switch for everyone.
ALTER TABLE licenses ADD COLUMN features TEXT NOT NULL DEFAULT '';
