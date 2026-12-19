-- Lets the owner close or open one customer app (0 = by the licence, 1 = closed, 2 = opened). Run once in the D1 console.
ALTER TABLE installs ADD COLUMN lock INTEGER NOT NULL DEFAULT 0;
