-- Chat files (pictures and files waiting to be downloaded). Run once in the D1 console.
CREATE TABLE IF NOT EXISTS chat_files (id TEXT PRIMARY KEY, chat INTEGER NOT NULL, sender TEXT NOT NULL, size INTEGER NOT NULL DEFAULT 0, created INTEGER NOT NULL, expires INTEGER NOT NULL, got INTEGER NOT NULL DEFAULT 0);
CREATE INDEX IF NOT EXISTS chat_files_chat ON chat_files(chat, sender, created);
CREATE INDEX IF NOT EXISTS chat_files_exp ON chat_files(expires);
