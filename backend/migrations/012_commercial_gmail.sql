-- Additive isolated commercial OAuth storage. Run only against an approved target.
CREATE TABLE IF NOT EXISTS commercial_gmail_state (
 state_hash TEXT PRIMARY KEY,
 actor_id TEXT NOT NULL UNIQUE,
 session_hash TEXT NOT NULL,
 verifier TEXT NOT NULL,
 expires_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS commercial_gmail_token (
 id INTEGER PRIMARY KEY CHECK (id=1),
 sender TEXT NOT NULL,
 subject TEXT NOT NULL,
 encrypted_refresh TEXT NOT NULL,
 updated_at INTEGER NOT NULL
);
