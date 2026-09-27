-- Clan members: a player is in at most one clan. role = leader | officer | member.
CREATE TABLE {prefix}clan_members (
    player    CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    clan_id   INT        NOT NULL,
    role      VARCHAR(8) NOT NULL,
    joined_at BIGINT     NOT NULL,
    PRIMARY KEY (player),
    INDEX {prefix}idx_clan_members_clan (clan_id),
    CONSTRAINT {prefix}fk_clan_members_player FOREIGN KEY (player) REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    CONSTRAINT {prefix}fk_clan_members_clan FOREIGN KEY (clan_id) REFERENCES {prefix}clans (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
