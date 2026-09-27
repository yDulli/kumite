package gg.kumite.paper.storage;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanColor;
import gg.kumite.core.clan.ClanMember;
import gg.kumite.core.clan.ClanNames;
import gg.kumite.core.clan.ClanRecord;
import gg.kumite.core.clan.ClanRole;
import gg.kumite.core.clan.ClanWarTally;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code clans}, {@code clan_members} and {@code clan_wars} tables. Kumite keeps every clan in memory
 * ({@code ClanService}); this class loads them once and writes every change.
 */
public final class ClanRepository {

    private static final Gson GSON = new Gson();

    private final Database database;
    private final PlayerRepository players;
    private final String clans;
    private final String members;
    private final String wars;
    private final String ratings;

    public ClanRepository(Database database, PlayerRepository players) {
        this.database = database;
        this.players = players;
        this.clans = database.table("clans");
        this.members = database.table("clan_members");
        this.wars = database.table("clan_wars");
        this.ratings = database.table("ratings");
    }

    /** Every clan with its members (names from the players table). */
    public CompletableFuture<List<Clan>> loadAll() {
        return database.supplyAsync(connection -> {
            Map<Long, Clan> found = new LinkedHashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT id, tag, name, created_at, rating,"
                    + " wars, wins, losses, draws, color FROM " + clans + " ORDER BY id");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    found.put(rows.getLong(1), new Clan(rows.getLong(1), rows.getString(2), rows.getString(3),
                            rows.getLong(4), new ClanRecord(rows.getDouble(5), rows.getInt(6), rows.getInt(7),
                            rows.getInt(8), rows.getInt(9)), ClanColor.byId(rows.getString(10)).orElse(null), Map.of()));
                }
            }
            Map<Long, Map<UUID, ClanMember>> byClan = new HashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT m.clan_id, m.player, p.name, m.role,"
                    + " m.joined_at FROM " + members + " m JOIN " + database.table("players") + " p ON p.uuid = m.player");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    UUID player = UUID.fromString(rows.getString(2));
                    ClanRole role = ClanRole.byId(rows.getString(4)).orElse(ClanRole.MEMBER);
                    byClan.computeIfAbsent(rows.getLong(1), id -> new LinkedHashMap<>())
                            .put(player, new ClanMember(player, rows.getString(3), role, rows.getLong(5)));
                }
            }
            List<Clan> result = new ArrayList<>();
            for (Clan clan : found.values()) {
                Map<UUID, ClanMember> list = byClan.getOrDefault(clan.id(), Map.of());
                if (!list.isEmpty()) {
                    result.add(new Clan(clan.id(), clan.tag(), clan.name(), clan.createdAt(), clan.record(), clan.color(),
                            list));
                }
            }
            return result;
        });
    }

    /** What happened when founding a clan. */
    public sealed interface Created {
        /** The new clan. */
        record Done(Clan clan) implements Created {
        }

        /** Another clan has this tag (any case). */
        record TagTaken() implements Created {
        }

        /** Another clan has this name (any case). */
        record NameTaken() implements Created {
        }
    }

    /** Founds a clan with the founder as leader (one transaction; tag and name must still be free). */
    public CompletableFuture<Created> create(String tag, String name, UUID founder, String founderName, long now) {
        return database.supplyAsync(connection -> transaction(connection, () -> {
            if (exists(connection, "tag_key", ClanNames.key(tag))) {
                return new Created.TagTaken();
            }
            if (exists(connection, "name_key", ClanNames.key(name))) {
                return new Created.NameTaken();
            }
            players.upsert(connection, founder, founderName, now);
            long id;
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + clans
                    + " (tag, tag_key, name, name_key, created_at, rating, wars, wins, losses, draws)"
                    + " VALUES (?, ?, ?, ?, ?, ?, 0, 0, 0, 0)", Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, tag);
                statement.setString(2, ClanNames.key(tag));
                statement.setString(3, name);
                statement.setString(4, ClanNames.key(name));
                statement.setLong(5, now);
                statement.setDouble(6, ClanRecord.START_RATING);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getLong(1);
                }
            }
            ClanMember leader = new ClanMember(founder, founderName, ClanRole.LEADER, now);
            insertMember(connection, id, leader);
            return new Created.Done(Clan.found(id, tag, name, leader));
        }));
    }

    public CompletableFuture<Void> addMember(long clan, ClanMember member) {
        return database.supplyAsync(connection -> transaction(connection, () -> {
            players.upsert(connection, member.player(), member.name(), member.joinedAt());
            insertMember(connection, clan, member);
            return null;
        }));
    }

    /** The tag's color, {@code null} for none. */
    public CompletableFuture<Void> setColor(long clan, ClanColor color) {
        return update("UPDATE " + clans + " SET color = ? WHERE id = ?", color == null ? "" : color.id(), clan);
    }

    /** Wars between the two clans (either side) that ended at or after {@code since}. */
    public CompletableFuture<Integer> countWars(long first, long second, long since) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM " + wars
                    + " WHERE ended_at >= ? AND ((first_clan = ? AND second_clan = ?) OR (first_clan = ? AND second_clan = ?))")) {
                statement.setLong(1, since);
                statement.setLong(2, first);
                statement.setLong(3, second);
                statement.setLong(4, second);
                statement.setLong(5, first);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() ? rows.getInt(1) : 0;
                }
            }
        });
    }

    public CompletableFuture<Void> removeMember(UUID player) {
        return update("DELETE FROM " + members + " WHERE player = ?", player.toString());
    }

    public CompletableFuture<Void> setRole(UUID player, ClanRole role) {
        return update("UPDATE " + members + " SET role = ? WHERE player = ?", role.id(), player.toString());
    }

    /** Hands the lead over: the old leader becomes an officer (one transaction). */
    public CompletableFuture<Void> transfer(UUID oldLeader, UUID newLeader) {
        return database.supplyAsync(connection -> transaction(connection, () -> {
            execute(connection, "UPDATE " + members + " SET role = ? WHERE player = ?", ClanRole.OFFICER.id(),
                    oldLeader.toString());
            execute(connection, "UPDATE " + members + " SET role = ? WHERE player = ?", ClanRole.LEADER.id(),
                    newLeader.toString());
            return null;
        }));
    }

    /** Deletes the clan and its memberships; its wars stay (without the clan id). */
    public CompletableFuture<Void> disband(long clan) {
        return database.supplyAsync(connection -> transaction(connection, () -> {
            execute(connection, "DELETE FROM " + members + " WHERE clan_id = ?", clan);
            execute(connection, "DELETE FROM " + clans + " WHERE id = ?", clan);
            return null;
        }));
    }

    /** Stores a finished war and both clans' new standing in one transaction. */
    public CompletableFuture<Void> saveWar(ClanWarRecord war, ClanRecord first, ClanRecord second) {
        return database.supplyAsync(connection -> transaction(connection, () -> {
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + wars
                    + " (id, first_clan, first_tag, first_name, second_clan, second_tag, second_name, kit,"
                    + " first_points, second_points, outcome, first_rating_before, first_rating_after,"
                    + " second_rating_before, second_rating_after, started_at, ended_at, duels)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, war.id());
                setNullableLong(statement, 2, war.firstClan());
                statement.setString(3, war.firstTag());
                statement.setString(4, war.firstName());
                setNullableLong(statement, 5, war.secondClan());
                statement.setString(6, war.secondTag());
                statement.setString(7, war.secondName());
                statement.setString(8, war.kit());
                statement.setInt(9, war.firstPoints());
                statement.setInt(10, war.secondPoints());
                statement.setString(11, war.outcome().name().toLowerCase(Locale.ROOT));
                statement.setDouble(12, war.firstRatingBefore());
                statement.setDouble(13, war.firstRatingAfter());
                statement.setDouble(14, war.secondRatingBefore());
                statement.setDouble(15, war.secondRatingAfter());
                statement.setLong(16, war.startedAt());
                statement.setLong(17, war.endedAt());
                statement.setString(18, GSON.toJson(war.duels().stream().map(StoredDuel::of).toList()));
                statement.executeUpdate();
            }
            if (war.firstClan() != null) {
                writeRecord(connection, war.firstClan(), first);
            }
            if (war.secondClan() != null) {
                writeRecord(connection, war.secondClan(), second);
            }
            return null;
        }));
    }

    /** The newest wars of a clan (either side), newest first. */
    public CompletableFuture<List<ClanWarRecord>> wars(long clan, int limit) {
        return database.supplyAsync(connection -> {
            List<ClanWarRecord> found = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT id, first_clan, first_tag, first_name,"
                    + " second_clan, second_tag, second_name, kit, first_points, second_points, outcome,"
                    + " first_rating_before, first_rating_after, second_rating_before, second_rating_after, started_at,"
                    + " ended_at, duels FROM " + wars + " WHERE first_clan = ? OR second_clan = ?"
                    + " ORDER BY ended_at DESC, id DESC LIMIT ?")) {
                statement.setLong(1, clan);
                statement.setLong(2, clan);
                statement.setInt(3, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        List<StoredDuel> duels = GSON.fromJson(rows.getString(18),
                                new TypeToken<List<StoredDuel>>() { }.getType());
                        found.add(new ClanWarRecord(rows.getString(1), nullableLong(rows, 2), rows.getString(3),
                                rows.getString(4), nullableLong(rows, 5), rows.getString(6), rows.getString(7),
                                rows.getString(8), rows.getInt(9), rows.getInt(10),
                                ClanWarTally.Outcome.valueOf(rows.getString(11).toUpperCase(Locale.ROOT)),
                                rows.getDouble(12), rows.getDouble(13), rows.getDouble(14), rows.getDouble(15),
                                rows.getLong(16), rows.getLong(17), duels.stream().map(StoredDuel::duel).toList()));
                    }
                }
            }
            return found;
        });
    }

    /**
     * The best placed rating of every clan member in a season (any kit), by clan – what the clan's strength is
     * calculated from.
     */
    public CompletableFuture<Map<Long, List<Double>>> bestRatings(int season) {
        return database.supplyAsync(connection -> {
            Map<Long, List<Double>> byClan = new HashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT m.clan_id, MAX(r.rating) FROM "
                    + members + " m JOIN " + ratings + " r ON r.player = m.player"
                    + " WHERE r.season = ? AND r.placements_left = 0 GROUP BY m.clan_id, m.player")) {
                statement.setInt(1, season);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        byClan.computeIfAbsent(rows.getLong(1), id -> new ArrayList<>()).add(rows.getDouble(2));
                    }
                }
            }
            return byClan;
        });
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /** The duel as JSON (player ids as text, the result lower case). */
    private record StoredDuel(String match, String first, String firstName, String second, String secondName,
                              String result) {

        static StoredDuel of(ClanWarRecord.Duel duel) {
            return new StoredDuel(duel.match(), duel.first().toString(), duel.firstName(), duel.second().toString(),
                    duel.secondName(), duel.result().name().toLowerCase(Locale.ROOT));
        }

        ClanWarRecord.Duel duel() {
            return new ClanWarRecord.Duel(match, UUID.fromString(first), firstName, UUID.fromString(second), secondName,
                    ClanWarTally.Duel.valueOf(result.toUpperCase(Locale.ROOT)));
        }
    }

    private void insertMember(Connection connection, long clan, ClanMember member) throws SQLException {
        execute(connection, "INSERT INTO " + members + " (player, clan_id, role, joined_at) VALUES (?, ?, ?, ?)",
                member.player().toString(), clan, member.role().id(), member.joinedAt());
    }

    private void writeRecord(Connection connection, long clan, ClanRecord record) throws SQLException {
        execute(connection, "UPDATE " + clans + " SET rating = ?, wars = ?, wins = ?, losses = ?, draws = ? WHERE id = ?",
                record.rating(), record.wars(), record.wins(), record.losses(), record.draws(), clan);
    }

    private boolean exists(Connection connection, String column, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM " + clans + " WHERE " + column
                + " = ?")) {
            statement.setString(1, key);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    private CompletableFuture<Void> update(String sql, Object... values) {
        return database.supplyAsync(connection -> {
            execute(connection, sql, values);
            return null;
        });
    }

    private static void execute(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            statement.executeUpdate();
        }
    }

    private interface Work<T> {
        T run() throws SQLException;
    }

    private static <T> T transaction(Connection connection, Work<T> work) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            T result = work.run();
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    private static Long nullableLong(ResultSet rows, int index) throws SQLException {
        long value = rows.getLong(index);
        return rows.wasNull() ? null : value;
    }
}
