-- Every finished match. id is a ULID (sortable by time). winner_team is NULL for draws and aborted matches.
CREATE TABLE {prefix}matches (
    id          CHAR(26)    NOT NULL PRIMARY KEY,
    kit         VARCHAR(32) NOT NULL,
    arena       VARCHAR(32) NOT NULL,
    ranked      BOOLEAN     NOT NULL,
    season      INT         NULL,
    started_at  BIGINT      NOT NULL,
    ended_at    BIGINT      NOT NULL,
    duration_ms BIGINT      NOT NULL,
    winner_team INT         NULL,
    end_reason  VARCHAR(16) NOT NULL
);

CREATE INDEX {prefix}idx_matches_started_at ON {prefix}matches (started_at);

-- The players of a match. stats = JSON combat statistics, final_inventory = items at the end (Paper item bytes).
CREATE TABLE {prefix}match_players (
    match_id        CHAR(26) NOT NULL REFERENCES {prefix}matches (id) ON DELETE CASCADE,
    player          CHAR(36) NOT NULL REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    team            INT      NOT NULL,
    rating_before   INT      NULL,
    rating_after    INT      NULL,
    stats           TEXT     NOT NULL,
    final_inventory BLOB     NULL,
    PRIMARY KEY (match_id, player)
);

CREATE INDEX {prefix}idx_match_players_player ON {prefix}match_players (player);
