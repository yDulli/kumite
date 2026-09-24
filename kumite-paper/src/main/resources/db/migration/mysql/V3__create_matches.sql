-- Every finished match. id is a ULID (sortable by time). winner_team is NULL for draws and aborted matches.
CREATE TABLE {prefix}matches (
    id          CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    kit         VARCHAR(32) NOT NULL,
    arena       VARCHAR(32) NOT NULL,
    ranked      BOOLEAN     NOT NULL,
    season      INT         NULL,
    started_at  BIGINT      NOT NULL,
    ended_at    BIGINT      NOT NULL,
    duration_ms BIGINT      NOT NULL,
    winner_team INT         NULL,
    end_reason  VARCHAR(16) NOT NULL,
    PRIMARY KEY (id),
    INDEX {prefix}idx_matches_started_at (started_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- The players of a match. stats = JSON combat statistics, final_inventory = items at the end (Paper item bytes).
CREATE TABLE {prefix}match_players (
    match_id        CHAR(26) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    player          CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    team            INT        NOT NULL,
    rating_before   INT        NULL,
    rating_after    INT        NULL,
    stats           TEXT       NOT NULL,
    final_inventory MEDIUMBLOB NULL,
    PRIMARY KEY (match_id, player),
    INDEX {prefix}idx_match_players_player (player),
    CONSTRAINT {prefix}fk_match_players_match FOREIGN KEY (match_id) REFERENCES {prefix}matches (id) ON DELETE CASCADE,
    CONSTRAINT {prefix}fk_match_players_player FOREIGN KEY (player) REFERENCES {prefix}players (uuid) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
