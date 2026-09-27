-- Clan members: a player is in at most one clan. role = leader | officer | member.
CREATE TABLE {prefix}clan_members (
    player    CHAR(36)   NOT NULL PRIMARY KEY REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    clan_id   INT        NOT NULL REFERENCES {prefix}clans (id) ON DELETE CASCADE,
    role      VARCHAR(8) NOT NULL,
    joined_at BIGINT     NOT NULL
);

CREATE INDEX {prefix}idx_clan_members_clan ON {prefix}clan_members (clan_id);
