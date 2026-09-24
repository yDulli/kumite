package gg.kumite.paper.storage;

import gg.kumite.core.rating.RatingRules;
import gg.kumite.core.rating.SoftReset;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code seasons} table. Starting a season ends the active one and copies its ratings soft-reset into the new
 * season – all in one transaction.
 */
public final class SeasonRepository {

    /** Result of starting a season. */
    public record Started(Season season, Season previous, int copiedRatings) {
    }

    private final Database database;
    private final RatingRepository ratings;
    private final String table;

    public SeasonRepository(Database database, RatingRepository ratings) {
        this.database = database;
        this.ratings = ratings;
        this.table = database.table("seasons");
    }

    /** All seasons, oldest first. Blocking: startup only. */
    public List<Season> loadBlocking() throws SQLException {
        return database.withConnection(this::loadAll);
    }

    public CompletableFuture<List<Season>> load() {
        return database.supplyAsync(this::loadAll);
    }

    private List<Season> loadAll(Connection connection) throws SQLException {
        List<Season> seasons = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, name, starts_at, ends_at, active FROM " + table + " ORDER BY id");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                long endsAt = rows.getLong(4);
                Long end = rows.wasNull() ? null : endsAt;
                seasons.add(new Season(rows.getInt(1), rows.getString(2), rows.getLong(3), end, rows.getBoolean(5)));
            }
        }
        return seasons;
    }

    /**
     * Ends the active season (if any) and starts a new one. Ratings of the previous season are copied with the soft
     * reset applied, so everyone starts close to their old strength with new placement games.
     *
     * @param previous the season to copy ratings from, or {@code null} for none
     */
    public CompletableFuture<Started> start(String name, long now, Season previous, SoftReset reset, RatingRules rules) {
        return database.supplyAsync(connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                endActive(connection, now);
                int id;
                try (PreparedStatement insert = connection.prepareStatement("INSERT INTO " + table
                        + " (name, starts_at, ends_at, active) VALUES (?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    insert.setString(1, name);
                    insert.setLong(2, now);
                    insert.setNull(3, Types.BIGINT);
                    insert.setBoolean(4, true);
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getInt(1);
                    }
                }
                int copied = previous == null ? 0 : ratings.softReset(connection, previous.id(), id, reset, rules);
                connection.commit();
                Season ended = previous == null ? null
                        : new Season(previous.id(), previous.name(), previous.startsAt(),
                        previous.endsAt() != null ? previous.endsAt() : now, false);
                return new Started(new Season(id, name, now, null, true), ended, copied);
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        });
    }

    /** Ends the active season without starting a new one (ranked pauses until the next season). */
    public CompletableFuture<Integer> end(long now) {
        return database.supplyAsync(connection -> endActive(connection, now));
    }

    private int endActive(Connection connection, long now) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("UPDATE " + table
                + " SET active = ?, ends_at = ? WHERE active = ?")) {
            update.setBoolean(1, false);
            update.setLong(2, now);
            update.setBoolean(3, true);
            return update.executeUpdate();
        }
    }
}
