-- Glicko-2 ratings per player, kit and season. placements_left > 0: still in placement games (no belt, not listed).
-- last_played = epoch millis of the last ranked game (the rating deviation grows while a player is inactive).
CREATE TABLE {prefix}ratings (
    player          CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    kit             VARCHAR(32) NOT NULL,
    season          INT         NOT NULL,
    rating          DOUBLE      NOT NULL,
    rd              DOUBLE      NOT NULL,
    volatility      DOUBLE      NOT NULL,
    games           INT         NOT NULL,
    wins            INT         NOT NULL,
    losses          INT         NOT NULL,
    placements_left INT         NOT NULL,
    peak            DOUBLE      NOT NULL,
    last_played     BIGINT      NOT NULL,
    PRIMARY KEY (player, kit, season),
    INDEX {prefix}idx_ratings_leaderboard (season, kit, placements_left, rating),
    CONSTRAINT {prefix}fk_ratings_player FOREIGN KEY (player) REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    CONSTRAINT {prefix}fk_ratings_season FOREIGN KEY (season) REFERENCES {prefix}seasons (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
