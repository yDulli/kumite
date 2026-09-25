package gg.kumite.paper.storage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import gg.kumite.core.player.PlayerSettings;
import gg.kumite.core.player.PlayerSettings.Toggle;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Player settings, stored as JSON in {@code players.settings}. Fields missing in stored JSON (e.g. settings added in
 * a later version) take the defaults.
 */
public final class SettingsRepository {

    private final Database database;
    private final PlayerRepository players;
    private final String table;

    public SettingsRepository(Database database, PlayerRepository players) {
        this.database = database;
        this.players = players;
        this.table = database.table("players");
    }

    /** A player's settings; {@code defaults} if they never changed any. */
    public CompletableFuture<PlayerSettings> load(UUID player, PlayerSettings defaults) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT settings FROM " + table
                    + " WHERE uuid = ?")) {
                statement.setString(1, player.toString());
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() ? decode(rows.getString(1), defaults) : defaults;
                }
            }
        });
    }

    /** Stores a player's settings (creates the player row if the join was not written yet). */
    public CompletableFuture<Void> save(UUID player, String name, PlayerSettings settings) {
        String json = encode(settings);
        return database.supplyAsync(connection -> {
            if (update(connection, player, json) == 0) {
                players.upsert(connection, player, name, System.currentTimeMillis());
                update(connection, player, json);
            }
            return null;
        });
    }

    private int update(Connection connection, UUID player, String json) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("UPDATE " + table
                + " SET settings = ? WHERE uuid = ?")) {
            statement.setString(1, json);
            statement.setString(2, player.toString());
            return statement.executeUpdate();
        }
    }

    static String encode(PlayerSettings settings) {
        JsonObject json = new JsonObject();
        for (Toggle toggle : Toggle.values()) {
            json.addProperty(toggle.id(), settings.get(toggle));
        }
        JsonObject trims = new JsonObject();
        settings.trims().forEach(trims::addProperty);
        json.add("trims", trims);
        return json.toString();
    }

    static PlayerSettings decode(String text, PlayerSettings defaults) {
        if (text == null || text.isBlank()) {
            return defaults;
        }
        JsonObject json;
        try {
            json = JsonParser.parseString(text).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return defaults;
        }
        PlayerSettings settings = defaults;
        for (Toggle toggle : Toggle.values()) {
            JsonElement value = json.get(toggle.id());
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                settings = settings.with(toggle, value.getAsBoolean());
            }
        }
        Map<String, String> trims = new HashMap<>();
        if (json.get("trims") instanceof JsonObject stored) {
            for (Map.Entry<String, JsonElement> entry : stored.entrySet()) {
                if (entry.getValue().isJsonPrimitive()) {
                    trims.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        }
        return new PlayerSettings(settings.duelRequests(), settings.allowSpectators(), settings.scoreboard(),
                settings.showPlayers(), trims);
    }
}
