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

CREATE TABLE IF NOT EXISTS commercial_gmail_outbox (
 id TEXT PRIMARY KEY, actor_id TEXT NOT NULL, session_hash TEXT NOT NULL,
 recipient_hash TEXT NOT NULL, content_hash TEXT NOT NULL, expires_at INTEGER NOT NULL,
 state TEXT NOT NULL CHECK(state IN ('preview','sending','sent','uncertain')),
 created_at INTEGER NOT NULL, claimed_at INTEGER, gmail_id TEXT
);
CREATE INDEX IF NOT EXISTS commercial_gmail_outbox_claimed ON commercial_gmail_outbox(claimed_at);
CREATE INDEX IF NOT EXISTS commercial_gmail_outbox_recipient ON commercial_gmail_outbox(recipient_hash,claimed_at);
