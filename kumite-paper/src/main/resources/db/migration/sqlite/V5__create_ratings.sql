-- Glicko-2 ratings per player, kit and season. placements_left > 0: still in placement games (no belt, not listed).
-- last_played = epoch millis of the last ranked game (the rating deviation grows while a player is inactive).
CREATE TABLE {prefix}ratings (
    player          CHAR(36)    NOT NULL REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    kit             VARCHAR(32) NOT NULL,
    season          INTEGER     NOT NULL REFERENCES {prefix}seasons (id) ON DELETE CASCADE,
    rating          DOUBLE      NOT NULL,
    rd              DOUBLE      NOT NULL,
    volatility      DOUBLE      NOT NULL,
    games           INT         NOT NULL,
    wins            INT         NOT NULL,
    losses          INT         NOT NULL,
    placements_left INT         NOT NULL,
    peak            DOUBLE      NOT NULL,
    last_played     BIGINT      NOT NULL,
    PRIMARY KEY (player, kit, season)
);

-- Leaderboards: the placed players of a kit and season, ordered by rating.
CREATE INDEX {prefix}idx_ratings_leaderboard ON {prefix}ratings (season, kit, placements_left, rating);
