-- Every player who has ever joined. Timestamps are epoch milliseconds.
CREATE TABLE {prefix}players (
    uuid       CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name       VARCHAR(16) NOT NULL,
    first_seen BIGINT      NOT NULL,
    last_seen  BIGINT      NOT NULL,
    settings   TEXT        NULL,
    PRIMARY KEY (uuid),
    INDEX {prefix}idx_players_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
