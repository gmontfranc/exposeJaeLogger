-- Small "latest known value" documents: a character's report list, the Warcraft Logs zone list.
-- They change over time, so they are overwritten on every successful fetch and only read back when
-- Warcraft Logs cannot be called (rate limit, outage) or the client asks for stored data only.

CREATE TABLE snapshot (
    snapshot_key VARCHAR(255)             NOT NULL PRIMARY KEY,
    payload      CLOB                     NOT NULL,
    fetched_at   TIMESTAMP WITH TIME ZONE NOT NULL
);
