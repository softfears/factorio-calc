-- Factories read from saves of the game. The census is packed JSON, always read whole.
CREATE TABLE world (
    id           UUID PRIMARY KEY,
    name         VARCHAR(200)             NOT NULL,
    missing_mods TEXT                     NOT NULL,
    census       BYTEA                    NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX world_created_at_idx ON world (created_at DESC);
