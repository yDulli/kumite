package gg.kumite.paper.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code players} table: every player who has ever joined.
 */
public final class PlayerRepository {

    private final Database database;
    private final String upsert;

    public PlayerRepository(Database database) {
        this.database = database;
        this.upsert = database.dialect().upsert(database.table("players"),
                List.of("uuid", "name", "first_seen", "last_seen"), List.of("uuid"), List.of("name", "last_seen"));
    }

    /** Records a join: creates the player or updates name and last-seen time. */
    public CompletableFuture<Void> recordJoin(UUID uuid, String name, long now) {
        return database.supplyAsync(connection -> {
            upsert(connection, uuid, name, now);
            return null;
        });
    }

    /** A player known to Kumite. */
    public record KnownPlayer(UUID uuid, String name) {
    }

    /** Finds a player by name, ignoring case; the most recently seen one if a name was reused. */
    public CompletableFuture<Optional<KnownPlayer>> find(String name) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT uuid, name FROM "
                    + database.table("players") + " WHERE name = ? ORDER BY last_seen DESC LIMIT 1")) {
                statement.setString(1, name);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next()
                            ? Optional.of(new KnownPlayer(UUID.fromString(rows.getString(1)), rows.getString(2)))
                            : Optional.empty();
                }
            }
        });
    }

    /** Finds a player by UUID. */
    public CompletableFuture<Optional<KnownPlayer>> find(UUID uuid) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT uuid, name FROM "
                    + database.table("players") + " WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next()
                            ? Optional.of(new KnownPlayer(UUID.fromString(rows.getString(1)), rows.getString(2)))
                            : Optional.empty();
                }
            }
        });
    }

    /** Same as {@link #recordJoin} on an existing connection (used inside other writes to satisfy foreign keys). */
    void upsert(Connection connection, UUID uuid, String name, long now) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(upsert)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, name);
            statement.setLong(3, now);
            statement.setLong(4, now);
            statement.executeUpdate();
        }
    }
}
