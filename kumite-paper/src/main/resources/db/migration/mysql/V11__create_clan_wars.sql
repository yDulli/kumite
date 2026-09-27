-- Finished clan wars. id is a ULID. The clans' tags and names are kept as they were, so the history stays readable
-- after a clan is disbanded (its id becomes NULL). outcome = first | second | draw; duels = JSON list of the duels.
CREATE TABLE {prefix}clan_wars (
    id                   CHAR(26)    NOT NULL,
    first_clan           INT         NULL,
    first_tag            VARCHAR(5)  NOT NULL,
    first_name           VARCHAR(24) NOT NULL,
    second_clan          INT         NULL,
    second_tag           VARCHAR(5)  NOT NULL,
    second_name          VARCHAR(24) NOT NULL,
    kit                  VARCHAR(32) NOT NULL,
    first_points         INT         NOT NULL,
    second_points        INT         NOT NULL,
    outcome              VARCHAR(8)  NOT NULL,
    first_rating_before  DOUBLE      NOT NULL,
    first_rating_after   DOUBLE      NOT NULL,
    second_rating_before DOUBLE      NOT NULL,
    second_rating_after  DOUBLE      NOT NULL,
    started_at           BIGINT      NOT NULL,
    ended_at             BIGINT      NOT NULL,
    duels                TEXT        NOT NULL,
    PRIMARY KEY (id),
    INDEX {prefix}idx_clan_wars_first (first_clan),
    INDEX {prefix}idx_clan_wars_second (second_clan),
    CONSTRAINT {prefix}fk_clan_wars_first FOREIGN KEY (first_clan) REFERENCES {prefix}clans (id) ON DELETE SET NULL,
    CONSTRAINT {prefix}fk_clan_wars_second FOREIGN KEY (second_clan) REFERENCES {prefix}clans (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
