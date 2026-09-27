-- Clans. tag_key and name_key are the lower-case tag and name: unique regardless of case. rating = Elo from clan
-- wars (starts at 1000), with the war record next to it.
CREATE TABLE {prefix}clans (
    id         INT         NOT NULL AUTO_INCREMENT,
    tag        VARCHAR(5)  NOT NULL,
    tag_key    VARCHAR(5)  NOT NULL,
    name       VARCHAR(24) NOT NULL,
    name_key   VARCHAR(24) NOT NULL,
    created_at BIGINT      NOT NULL,
    rating     DOUBLE      NOT NULL,
    wars       INT         NOT NULL,
    wins       INT         NOT NULL,
    losses     INT         NOT NULL,
    draws      INT         NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY {prefix}idx_clans_tag_key (tag_key),
    UNIQUE KEY {prefix}idx_clans_name_key (name_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
