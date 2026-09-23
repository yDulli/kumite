-- Players' arrangements of kit items. layout = 36 comma-separated kit slot indices (-1 = empty),
-- revision = content hash of the kit when the layout was saved (layouts of changed kits are ignored).
CREATE TABLE {prefix}kit_layouts (
    player     CHAR(36)     NOT NULL REFERENCES {prefix}players (uuid) ON DELETE CASCADE,
    kit        VARCHAR(32)  NOT NULL,
    layout     VARCHAR(255) NOT NULL,
    revision   CHAR(16)     NOT NULL,
    updated_at BIGINT       NOT NULL,
    PRIMARY KEY (player, kit)
);
