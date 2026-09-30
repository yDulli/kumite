-- Finished events (tournaments, Sumo events, king of the hill). id is a ULID; type = tournament | sumo | koth.
-- data = JSON with the bracket, the fights or the points, whatever the type has.
CREATE TABLE {prefix}events (
    id          CHAR(26)    NOT NULL,
    type        VARCHAR(16) NOT NULL,
    kit         VARCHAR(32) NOT NULL,
    host        VARCHAR(16) NOT NULL,
    started_at  BIGINT      NOT NULL,
    ended_at    BIGINT      NOT NULL,
    players     INT         NOT NULL,
    winner      CHAR(36)    NULL,
    winner_name VARCHAR(16) NULL,
    data        MEDIUMTEXT  NOT NULL,
    PRIMARY KEY (id),
    INDEX {prefix}idx_events_ended_at (ended_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
