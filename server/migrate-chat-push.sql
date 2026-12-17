-- For a database where the chat tables were made before push (1.54.0). Run once (in the D1 console, or:
--   npx wrangler d1 execute carlink --remote --file=migrate-chat-push.sql)
ALTER TABLE chat_fps ADD COLUMN push TEXT NOT NULL DEFAULT '';
