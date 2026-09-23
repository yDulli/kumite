-- Players' arrangements of kit items. layout = 36 comma-separated kit slot indices (-1 = empty),
-- revision = content hash of the kit when the layout was saved (layouts of changed kits are ignored).
CREATE TABLE {prefix}kit_layouts (
    player     CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    kit        VARCHAR(32)  NOT NULL,
    layout     VARCHAR(255) NOT NULL,
    revision   CHAR(16)     NOT NULL,
    updated_at BIGINT       NOT NULL,
    PRIMARY KEY (player, kit),
    CONSTRAINT {prefix}fk_kit_layouts_player FOREIGN KEY (player) REFERENCES {prefix}players (uuid) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
