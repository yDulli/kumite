package gg.kumite.paper.storage;

import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.rating.RatingRules;
import gg.kumite.core.rating.SoftReset;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code ratings} table: Glicko-2 ratings per player, kit and season, and the leaderboards built from it.
 */
public final class RatingRepository {

    /**
     * One row of a leaderboard.
     *
     * @param position 1 = best
     */
    public record LeaderboardEntry(int position, UUID player, String name, PlayerRating rating) {
    }

    private static final String COLUMNS = "rating, rd, volatility, games, wins, losses, placements_left, peak, last_played";
    private static final int BATCH = 500;

    private final Database database;
    private final String table;
    private final String players;
    private final String upsert;

    public RatingRepository(Database database) {
        this.database = database;
        this.table = database.table("ratings");
        this.players = database.table("players");
        List<String> values = List.of("rating", "rd", "volatility", "games", "wins", "losses", "placements_left", "peak",
                "last_played");
        List<String> columns = new ArrayList<>(List.of("player", "kit", "season"));
        columns.addAll(values);
        this.upsert = database.dialect().upsert(table, columns, List.of("player", "kit", "season"), values);
    }

    /** All ratings of a player in a season, by kit. */
    public CompletableFuture<Map<String, PlayerRating>> load(UUID player, int season) {
        return database.supplyAsync(connection -> {
            Map<String, PlayerRating> ratings = new HashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT kit, " + COLUMNS + " FROM " + table
                    + " WHERE player = ? AND season = ?")) {
                statement.setString(1, player.toString());
                statement.setInt(2, season);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        ratings.put(rows.getString(1), read(rows, 2));
                    }
                }
            }
            return ratings;
        });
    }

    /** The best placed players of a kit in a season. */
    public CompletableFuture<List<LeaderboardEntry>> top(int season, String kit, int limit) {
        return database.supplyAsync(connection -> {
            List<LeaderboardEntry> entries = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT r.player, p.name, r.rating, r.rd,"
                    + " r.volatility, r.games, r.wins, r.losses, r.placements_left, r.peak, r.last_played FROM " + table
                    + " r JOIN " + players + " p ON p.uuid = r.player"
                    + " WHERE r.season = ? AND r.kit = ? AND r.placements_left = 0"
                    + " ORDER BY r.rating DESC, r.player LIMIT ?")) {
                statement.setInt(1, season);
                statement.setString(2, kit);
                statement.setInt(3, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        entries.add(new LeaderboardEntry(entries.size() + 1, UUID.fromString(rows.getString(1)),
                                rows.getString(2), read(rows, 3)));
                    }
                }
            }
            return entries;
        });
    }

    /** Leaderboard position of a placed player with this rating (1 = best). */
    public CompletableFuture<Integer> position(int season, String kit, double rating) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM " + table
                    + " WHERE season = ? AND kit = ? AND placements_left = 0 AND rating > ?")) {
                statement.setInt(1, season);
                statement.setString(2, kit);
                statement.setDouble(3, rating);
                try (ResultSet rows = statement.executeQuery()) {
                    rows.next();
                    return rows.getInt(1) + 1;
                }
            }
        });
    }

    /** Number of placed players of a kit in a season. */
    public CompletableFuture<Integer> placed(int season, String kit) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM " + table
                    + " WHERE season = ? AND kit = ? AND placements_left = 0")) {
                statement.setInt(1, season);
                statement.setString(2, kit);
                try (ResultSet rows = statement.executeQuery()) {
                    rows.next();
                    return rows.getInt(1);
                }
            }
        });
    }

    /** Writes a rating (inside the transaction of a match result). */
    void write(Connection connection, UUID player, String kit, int season, PlayerRating rating) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(upsert)) {
            bind(statement, player, kit, season, rating);
            statement.executeUpdate();
        }
    }

    /**
     * Copies every rating of {@code from} into {@code to}, soft-reset (inside the transaction that starts the season).
     *
     * @return number of copied ratings
     */
    int softReset(Connection connection, int from, int to, SoftReset reset, RatingRules rules) throws SQLException {
        record Row(UUID player, String kit, PlayerRating rating) {
        }
        // Read everything first: writing into the table while a cursor over it is open is undefined in SQLite.
        List<Row> old = new ArrayList<>();
        try (PreparedStatement select = connection.prepareStatement("SELECT player, kit, " + COLUMNS + " FROM " + table
                + " WHERE season = ?")) {
            select.setInt(1, from);
            try (ResultSet rows = select.executeQuery()) {
                while (rows.next()) {
                    old.add(new Row(UUID.fromString(rows.getString(1)), rows.getString(2), read(rows, 3)));
                }
            }
        }
        try (PreparedStatement insert = connection.prepareStatement(upsert)) {
            int count = 0;
            for (Row row : old) {
                bind(insert, row.player(), row.kit(), to, reset.apply(row.rating(), rules));
                insert.addBatch();
                if (++count % BATCH == 0) {
                    insert.executeBatch();
                }
            }
            insert.executeBatch();
        }
        return old.size();
    }

    /** Test and tooling helper: writes many ratings in one transaction. */
    public CompletableFuture<Void> writeAll(int season, String kit, Map<UUID, PlayerRating> ratings) {
        return database.supplyAsync(connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (PreparedStatement insert = connection.prepareStatement(upsert)) {
                int count = 0;
                for (Map.Entry<UUID, PlayerRating> entry : ratings.entrySet()) {
                    bind(insert, entry.getKey(), kit, season, entry.getValue());
                    insert.addBatch();
                    if (++count % BATCH == 0) {
                        insert.executeBatch();
                    }
                }
                insert.executeBatch();
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
            return null;
        });
    }

    private static void bind(PreparedStatement statement, UUID player, String kit, int season, PlayerRating rating)
            throws SQLException {
        statement.setString(1, player.toString());
        statement.setString(2, kit);
        statement.setInt(3, season);
        statement.setDouble(4, rating.rating());
        statement.setDouble(5, rating.deviation());
        statement.setDouble(6, rating.volatility());
        statement.setInt(7, rating.games());
        statement.setInt(8, rating.wins());
        statement.setInt(9, rating.losses());
        statement.setInt(10, rating.placementsLeft());
        statement.setDouble(11, rating.peak());
        statement.setLong(12, rating.lastPlayed());
    }

    private static PlayerRating read(ResultSet rows, int first) throws SQLException {
        return new PlayerRating(rows.getDouble(first), rows.getDouble(first + 1), rows.getDouble(first + 2),
                rows.getInt(first + 3), rows.getInt(first + 4), rows.getInt(first + 5), rows.getInt(first + 6),
                rows.getDouble(first + 7), rows.getLong(first + 8));
    }
}
