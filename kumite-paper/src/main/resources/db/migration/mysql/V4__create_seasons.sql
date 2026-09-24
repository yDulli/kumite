-- Ranked seasons. At most one is active; ended seasons keep their ratings, so old leaderboards stay available.
CREATE TABLE {prefix}seasons (
    id        INT         NOT NULL AUTO_INCREMENT,
    name      VARCHAR(64) NOT NULL,
    starts_at BIGINT      NOT NULL,
    ends_at   BIGINT      NULL,
    active    BOOLEAN     NOT NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
