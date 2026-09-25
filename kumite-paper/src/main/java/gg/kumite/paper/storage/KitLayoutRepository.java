package gg.kumite.paper.storage;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code kit_layouts} table.
 */
public final class KitLayoutRepository {

    /**
     * A stored layout.
     *
     * @param layout   encoded layout
     * @param revision kit content hash at save time
     * @param items    the whole arrangement as Paper item bytes (kit room kits only), or {@code null}
     */
    public record StoredLayout(String layout, String revision, byte[] items) {

        /** An ordinary layout (order of the kit's items). */
        public StoredLayout(String layout, String revision) {
            this(layout, revision, null);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof StoredLayout stored && layout.equals(stored.layout)
                    && revision.equals(stored.revision) && Arrays.equals(items, stored.items);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * layout.hashCode() + revision.hashCode()) + Arrays.hashCode(items);
        }

        @Override
        public String toString() {
            return "StoredLayout[" + layout + "@" + revision + (items == null ? "" : ", " + items.length + " bytes") + "]";
        }
    }

    private final Database database;
    private final PlayerRepository players;
    private final String table;
    private final String upsert;

    public KitLayoutRepository(Database database, PlayerRepository players) {
        this.database = database;
        this.players = players;
        this.table = database.table("kit_layouts");
        this.upsert = database.dialect().upsert(table, List.of("player", "kit", "layout", "revision", "items", "updated_at"),
                List.of("player", "kit"), List.of("layout", "revision", "items", "updated_at"));
    }

    /** All layouts of a player, keyed by kit id. */
    public CompletableFuture<Map<String, StoredLayout>> load(UUID player) {
        return database.supplyAsync(connection -> {
            Map<String, StoredLayout> layouts = new HashMap<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT kit, layout, revision, items FROM " + table + " WHERE player = ?")) {
                statement.setString(1, player.toString());
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        layouts.put(rows.getString(1), new StoredLayout(rows.getString(2), rows.getString(3),
                                rows.getBytes(4)));
                    }
                }
            }
            return layouts;
        });
    }

    /** Stores a layout; makes sure the player row exists first. */
    public CompletableFuture<Void> save(UUID player, String playerName, String kit, StoredLayout layout) {
        return database.supplyAsync(connection -> {
            long now = System.currentTimeMillis();
            players.upsert(connection, player, playerName, now);
            try (PreparedStatement statement = connection.prepareStatement(upsert)) {
                statement.setString(1, player.toString());
                statement.setString(2, kit);
                statement.setString(3, layout.layout());
                statement.setString(4, layout.revision());
                if (layout.items() == null) {
                    statement.setNull(5, Types.BLOB);
                } else {
                    statement.setBytes(5, layout.items());
                }
                statement.setLong(6, now);
                statement.executeUpdate();
            }
            return null;
        });
    }

    /** Removes a player's layout for a kit (back to the kit's own arrangement). */
    public CompletableFuture<Void> delete(UUID player, String kit) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM " + table + " WHERE player = ? AND kit = ?")) {
                statement.setString(1, player.toString());
                statement.setString(2, kit);
                statement.executeUpdate();
            }
            return null;
        });
    }

    /** Removes every layout of a kit, e.g. when the kit is deleted. */
    public CompletableFuture<Void> deleteKit(String kit) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + table + " WHERE kit = ?")) {
                statement.setString(1, kit);
                statement.executeUpdate();
            }
            return null;
        });
    }
}
