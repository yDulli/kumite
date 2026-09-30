package gg.kumite.paper.storage;

import java.util.List;

/**
 * All schema migrations in order. Append new ones at the end and add their SQL for every {@link SqlDialect}.
 * Never modify a migration that has been released: its checksum is stored and verified.
 */
public final class Migrations {

    public static final List<Migration> ALL = List.of(
            new Migration(1, "create_players"),
            new Migration(2, "create_kit_layouts"),
            new Migration(3, "create_matches"),
            new Migration(4, "create_seasons"),
            new Migration(5, "create_ratings"),
            new Migration(6, "create_player_kit_stats"),
            new Migration(7, "add_kit_layout_items"),
            new Migration(8, "add_match_mode"),
            new Migration(9, "create_clans"),
            new Migration(10, "create_clan_members"),
            new Migration(11, "create_clan_wars"),
            new Migration(12, "add_clan_color"),
            new Migration(13, "create_events"));

    private Migrations() {
    }
}
