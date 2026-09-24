package gg.kumite.paper.storage;

import gg.kumite.core.stats.KitStats;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code player_kit_stats} table: all-time wins, losses, kills, deaths and streaks per player and kit.
 */
public final class StatsRepository {

    private static final String COLUMNS = "wins, losses, draws, kills, deaths, current_streak, best_streak";

    private final Database database;
    private final String table;
    private final String upsert;

    public StatsRepository(Database database) {
        this.database = database;
        this.table = database.table("player_kit_stats");
        List<String> values = List.of("wins", "losses", "draws", "kills", "deaths", "current_streak", "best_streak");
        this.upsert = database.dialect().upsert(table,
                List.of("player", "kit", "wins", "losses", "draws", "kills", "deaths", "current_streak", "best_streak"),
                List.of("player", "kit"), values);
    }

    /** A player's stats by kit. */
    public CompletableFuture<Map<String, KitStats>> load(UUID player) {
        return database.supplyAsync(connection -> {
            Map<String, KitStats> stats = new HashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT kit, " + COLUMNS + " FROM " + table
                    + " WHERE player = ?")) {
                statement.setString(1, player.toString());
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        stats.put(rows.getString(1), new KitStats(rows.getInt(2), rows.getInt(3), rows.getInt(4),
                                rows.getInt(5), rows.getInt(6), rows.getInt(7), rows.getInt(8)));
                    }
                }
            }
            return stats;
        });
    }

    /**
     * Adds one match to a player's stats (inside the transaction of a match result). Match results are written one
     * after another, so reading and writing the row here is safe.
     *
     * @return the new stats
     */
    KitStats apply(Connection connection, UUID player, String kit, KitStats.Result result, int kills, int deaths)
            throws SQLException {
        KitStats current = KitStats.EMPTY;
        try (PreparedStatement select = connection.prepareStatement("SELECT " + COLUMNS + " FROM " + table
                + " WHERE player = ? AND kit = ?")) {
            select.setString(1, player.toString());
            select.setString(2, kit);
            try (ResultSet rows = select.executeQuery()) {
                if (rows.next()) {
                    current = new KitStats(rows.getInt(1), rows.getInt(2), rows.getInt(3), rows.getInt(4),
                            rows.getInt(5), rows.getInt(6), rows.getInt(7));
                }
            }
        }
        KitStats updated = current.after(result, kills, deaths);
        try (PreparedStatement statement = connection.prepareStatement(upsert)) {
            statement.setString(1, player.toString());
            statement.setString(2, kit);
            statement.setInt(3, updated.wins());
            statement.setInt(4, updated.losses());
            statement.setInt(5, updated.draws());
            statement.setInt(6, updated.kills());
            statement.setInt(7, updated.deaths());
            statement.setInt(8, updated.currentStreak());
            statement.setInt(9, updated.bestStreak());
            statement.executeUpdate();
        }
        return updated;
    }
}
