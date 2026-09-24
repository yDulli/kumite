package gg.kumite.paper.storage;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.kumite.core.match.CombatStats;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code matches} and {@code match_players} tables. A match is written in one transaction.
 */
public final class MatchRepository {

    private static final Gson GSON = new Gson();
    /** Extra field in the stats JSON next to the {@link CombatStats.Summary} fields. */
    private static final String HEALTH = "finalHealth";

    private final Database database;
    private final PlayerRepository players;
    private final String matches;
    private final String matchPlayers;

    public MatchRepository(Database database, PlayerRepository players) {
        this.database = database;
        this.players = players;
        this.matches = database.table("matches");
        this.matchPlayers = database.table("match_players");
    }

    /** Stores a finished match. */
    public CompletableFuture<Void> save(MatchRecord record) {
        return database.supplyAsync(connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                insert(connection, record);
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

    private void insert(Connection connection, MatchRecord record) throws SQLException {
        for (MatchRecord.Participant player : record.players()) {
            players.upsert(connection, player.uuid(), player.name(), record.endedAt());
        }
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + matches
                + " (id, kit, arena, ranked, season, started_at, ended_at, duration_ms, winner_team, end_reason)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, record.id());
            statement.setString(2, record.kit());
            statement.setString(3, record.arena());
            statement.setBoolean(4, record.ranked());
            setNullableInt(statement, 5, record.season());
            statement.setLong(6, record.startedAt());
            statement.setLong(7, record.endedAt());
            statement.setLong(8, record.durationMillis());
            setNullableInt(statement, 9, record.winnerTeam());
            statement.setString(10, record.endReason().id());
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + matchPlayers
                + " (match_id, player, team, rating_before, rating_after, stats, final_inventory)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            for (MatchRecord.Participant player : record.players()) {
                statement.setString(1, record.id());
                statement.setString(2, player.uuid().toString());
                statement.setInt(3, player.team());
                setNullableInt(statement, 4, player.ratingBefore());
                setNullableInt(statement, 5, player.ratingAfter());
                JsonObject stats = GSON.toJsonTree(player.stats()).getAsJsonObject();
                stats.addProperty(HEALTH, Math.round(player.finalHealth() * 10) / 10.0);
                statement.setString(6, GSON.toJson(stats));
                if (player.finalInventory() == null) {
                    statement.setNull(7, Types.BLOB);
                } else {
                    statement.setBytes(7, player.finalInventory());
                }
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    /**
     * A player's stored end-of-match state, for the inventory view of older matches.
     *
     * @param health health at the end, -1 if not stored
     */
    public record StoredParticipant(String name, CombatStats.Summary stats, double health, byte[] finalInventory,
                                    String kit) {
    }

    public CompletableFuture<Optional<StoredParticipant>> participant(String matchId, UUID player) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT p.name, mp.stats, mp.final_inventory, m.kit"
                    + " FROM " + matchPlayers + " mp JOIN " + matches + " m ON m.id = mp.match_id"
                    + " JOIN " + database.table("players") + " p ON p.uuid = mp.player"
                    + " WHERE mp.match_id = ? AND mp.player = ?")) {
                statement.setString(1, matchId);
                statement.setString(2, player.toString());
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }
                    JsonObject stats = JsonParser.parseString(rows.getString(2)).getAsJsonObject();
                    double health = stats.has(HEALTH) ? stats.get(HEALTH).getAsDouble() : -1;
                    return Optional.of(new StoredParticipant(rows.getString(1),
                            GSON.fromJson(stats, CombatStats.Summary.class), health, rows.getBytes(3), rows.getString(4)));
                }
            }
        });
    }

    /** Number of stored matches (for tests and statistics). */
    public CompletableFuture<Integer> count() {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM " + matches);
                 ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        });
    }

    private static void setNullableInt(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }
}
