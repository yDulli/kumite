-- All-time statistics per player and kit, ranked and unranked. current_streak = wins in a row right now.
CREATE TABLE {prefix}player_kit_stats (
    player         CHAR(36)    NOT NULL REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    kit            VARCHAR(32) NOT NULL,
    wins           INT         NOT NULL,
    losses         INT         NOT NULL,
    draws          INT         NOT NULL,
    kills          INT         NOT NULL,
    deaths         INT         NOT NULL,
    current_streak INT         NOT NULL,
    best_streak    INT         NOT NULL,
    PRIMARY KEY (player, kit)
);
