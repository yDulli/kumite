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
            new Migration(3, "create_matches"));

    private Migrations() {
    }
}
