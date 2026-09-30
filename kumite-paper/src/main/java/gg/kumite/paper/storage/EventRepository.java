package gg.kumite.paper.storage;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The {@code events} table: finished tournaments, Sumo events and king of the hill rounds. */
public final class EventRepository {

    /**
     * A finished event.
     *
     * @param type   tournament, sumo or koth
     * @param winner {@code null} if nobody won (a king of the hill that ran out of time without points); cancelled
     *               events are not stored
     * @param data   JSON with the bracket, fights or points (written and read by the event service)
     */
    public record StoredEvent(String id, String type, String kit, String host, long startedAt, long endedAt, int players,
                              UUID winner, String winnerName, String data) {
    }

    private final Database database;
    private final String events;

    public EventRepository(Database database) {
        this.database = database;
        this.events = database.table("events");
    }

    public CompletableFuture<Void> save(StoredEvent event) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + events
                    + " (id, type, kit, host, started_at, ended_at, players, winner, winner_name, data)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, event.id());
                statement.setString(2, event.type());
                statement.setString(3, event.kit());
                statement.setString(4, event.host());
                statement.setLong(5, event.startedAt());
                statement.setLong(6, event.endedAt());
                statement.setInt(7, event.players());
                if (event.winner() == null) {
                    statement.setNull(8, Types.CHAR);
                    statement.setNull(9, Types.VARCHAR);
                } else {
                    statement.setString(8, event.winner().toString());
                    statement.setString(9, event.winnerName());
                }
                statement.setString(10, event.data());
                statement.executeUpdate();
            }
            return null;
        });
    }

    /** The newest events, newest first. */
    public CompletableFuture<List<StoredEvent>> recent(int limit) {
        return database.supplyAsync(connection -> {
            List<StoredEvent> found = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT id, type, kit, host, started_at,"
                    + " ended_at, players, winner, winner_name, data FROM " + events + " ORDER BY ended_at DESC, id DESC"
                    + " LIMIT ?")) {
                statement.setInt(1, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        found.add(read(rows));
                    }
                }
            }
            return found;
        });
    }

    public CompletableFuture<Optional<StoredEvent>> find(String id) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT id, type, kit, host, started_at,"
                    + " ended_at, players, winner, winner_name, data FROM " + events + " WHERE id = ?")) {
                statement.setString(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() ? Optional.of(read(rows)) : Optional.empty();
                }
            }
        });
    }

    private static StoredEvent read(ResultSet rows) throws SQLException {
        String winner = rows.getString(8);
        return new StoredEvent(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4),
                rows.getLong(5), rows.getLong(6), rows.getInt(7), winner == null ? null : UUID.fromString(winner),
                rows.getString(9), rows.getString(10));
    }
}
