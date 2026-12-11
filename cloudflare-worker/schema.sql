CREATE TABLE IF NOT EXISTS device (
 id INTEGER PRIMARY KEY CHECK(id = 1), seen INTEGER NOT NULL,
 version TEXT NOT NULL, enabled INTEGER NOT NULL, refreshing INTEGER NOT NULL, sources INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS commands (
 id TEXT PRIMARY KEY, created INTEGER NOT NULL, state TEXT NOT NULL
 CHECK(state IN ('queued','dispatched','accepted','rejected','expired'))
);
CREATE INDEX IF NOT EXISTS commands_state_created ON commands(state, created);
