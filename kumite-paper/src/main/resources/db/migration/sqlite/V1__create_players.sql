-- Every player who has ever joined. Timestamps are epoch milliseconds.
CREATE TABLE {prefix}players (
    uuid       CHAR(36)    NOT NULL PRIMARY KEY,
    name       VARCHAR(16) NOT NULL COLLATE NOCASE,
    first_seen BIGINT      NOT NULL,
    last_seen  BIGINT      NOT NULL,
    settings   TEXT        NULL
);

CREATE INDEX {prefix}idx_players_name ON {prefix}players (name);
