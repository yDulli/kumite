package gg.kumite.paper.storage;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.MatchMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The {@code matches} and {@code match_players} tables. Everything a match changes (record, ratings, kit stats) is
 * written in one transaction, and match results are written strictly one after another, so a player's ratings and
 * stats can never be overwritten by an older result - also with a multi-connection MySQL pool.
 */
public final class MatchRepository {

    private static final Gson GSON = new Gson();
    /** Extra field in the stats JSON next to the {@link CombatStats.Summary} fields. */
    private static final String HEALTH = "finalHealth";

    private final Database database;
    private final PlayerRepository players;
    private final RatingRepository ratings;
    private final StatsRepository stats;
    private final String matches;
    private final String matchPlayers;
    private CompletableFuture<Void> lastWrite = CompletableFuture.completedFuture(null);

    public MatchRepository(Database database, PlayerRepository players, RatingRepository ratings,
                           StatsRepository stats) {
        this.database = database;
        this.players = players;
        this.ratings = ratings;
        this.stats = stats;
        this.matches = database.table("matches");
        this.matchPlayers = database.table("match_players");
    }

    /** Completes once every match result saved so far is written (successfully or not). */
    public synchronized CompletableFuture<Void> flushed() {
        return lastWrite.handle((ignored, error) -> null);
    }

    /** Stores a finished match without rating or stats changes. */
    public CompletableFuture<Void> save(MatchRecord record) {
        return save(new MatchResult(record, List.of(), List.of()));
    }

    /** Stores a finished match with its rating and stats changes in one transaction, after all earlier results. */
    public synchronized CompletableFuture<Void> save(MatchResult result) {
        CompletableFuture<Void> write = lastWrite.handle((ignored, error) -> null)
                .thenCompose(ignored -> database.supplyAsync(connection -> {
                    boolean autoCommit = connection.getAutoCommit();
                    connection.setAutoCommit(false);
                    try {
                        insert(connection, result.record());
                        for (MatchResult.RatingWrite rating : result.ratings()) {
                            ratings.write(connection, rating.player(), rating.kit(), rating.season(), rating.rating());
                        }
                        for (MatchResult.StatsWrite change : result.stats()) {
                            stats.apply(connection, change.player(), change.kit(), change.result(), change.kills(),
                                    change.deaths());
                        }
                        connection.commit();
                    } catch (SQLException e) {
                        connection.rollback();
                        throw e;
                    } finally {
                        connection.setAutoCommit(autoCommit);
                    }
                    return null;
                }));
        lastWrite = write;
        return write;
    }

    private void insert(Connection connection, MatchRecord record) throws SQLException {
        for (MatchRecord.Participant player : record.players()) {
            players.upsert(connection, player.uuid(), player.name(), record.endedAt());
        }
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO " + matches
                + " (id, kit, arena, ranked, season, started_at, ended_at, duration_ms, winner_team, end_reason, mode)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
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
            statement.setString(11, record.mode().id());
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

    /**
     * One player of a stored match, for the match page.
     *
     * @param ratingBefore rating before (ranked), or {@code null}
     * @param health       health at the end, -1 if not stored
     */
    public record StoredPlayer(UUID uuid, String name, int team, Integer ratingBefore, Integer ratingAfter,
                               CombatStats.Summary stats, double health) {
    }

    /**
     * A stored match with all its players, for the match page.
     *
     * @param winnerTeam the winning team, or {@code null} for a draw or an aborted match
     */
    public record StoredMatch(String id, String kit, String arena, boolean ranked, Integer season, MatchMode mode,
                              long startedAt, long endedAt, long durationMillis, Integer winnerTeam, String endReason,
                              List<StoredPlayer> players) {
    }

    /** A match with all its players (ordered by team), or empty if there is none with that id. */
    public CompletableFuture<Optional<StoredMatch>> find(String id) {
        return database.supplyAsync(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT m.kit, m.arena, m.ranked, m.season,"
                    + " m.mode, m.started_at, m.ended_at, m.duration_ms, m.winner_team, m.end_reason, mp.player, p.name,"
                    + " mp.team, mp.rating_before, mp.rating_after, mp.stats"
                    + " FROM " + matches + " m JOIN " + matchPlayers + " mp ON mp.match_id = m.id"
                    + " JOIN " + database.table("players") + " p ON p.uuid = mp.player"
                    + " WHERE m.id = ? ORDER BY mp.team, p.name")) {
                statement.setString(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    List<StoredPlayer> players = new ArrayList<>();
                    StoredMatch match = null;
                    while (rows.next()) {
                        if (match == null) {
                            int season = rows.getInt(4);
                            Integer seasonId = rows.wasNull() ? null : season;
                            int winner = rows.getInt(9);
                            Integer winnerTeam = rows.wasNull() ? null : winner;
                            match = new StoredMatch(id, rows.getString(1), rows.getString(2), rows.getBoolean(3),
                                    seasonId, MatchMode.byId(rows.getString(5)).orElse(MatchMode.SOLO), rows.getLong(6),
                                    rows.getLong(7), rows.getLong(8), winnerTeam, rows.getString(10), players);
                        }
                        int before = rows.getInt(14);
                        Integer ratingBefore = rows.wasNull() ? null : before;
                        int after = rows.getInt(15);
                        Integer ratingAfter = rows.wasNull() ? null : after;
                        JsonObject stats = JsonParser.parseString(rows.getString(16)).getAsJsonObject();
                        double health = stats.has(HEALTH) ? stats.get(HEALTH).getAsDouble() : -1;
                        players.add(new StoredPlayer(UUID.fromString(rows.getString(11)), rows.getString(12),
                                rows.getInt(13), ratingBefore, ratingAfter,
                                GSON.fromJson(stats, CombatStats.Summary.class), health));
                    }
                    return match == null ? Optional.<StoredMatch>empty()
                            : Optional.of(new StoredMatch(match.id(), match.kit(), match.arena(), match.ranked(),
                                    match.season(), match.mode(), match.startedAt(), match.endedAt(),
                                    match.durationMillis(), match.winnerTeam(), match.endReason(), List.copyOf(players)));
                }
            }
        });
    }

    /**
     * A player's recent match as shown in their history.
     *
     * @param result       win, loss, draw or aborted
     * @param opponents    names of the other team(s)
     * @param ratingBefore rating before (ranked), or {@code null}
     * @param ratingAfter  rating after (ranked), or {@code null}
     */
    public record HistoryEntry(String matchId, String kit, boolean ranked, MatchMode mode, long endedAt,
                               long durationMillis, String result, String reason, List<String> opponents,
                               Integer ratingBefore, Integer ratingAfter) {
    }

    /** A player's latest matches, newest first. */
    public CompletableFuture<List<HistoryEntry>> history(UUID player, int limit) {
        return database.supplyAsync(connection -> {
            Map<String, HistoryEntry> entries = new LinkedHashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT m.id, m.kit, m.ranked, m.ended_at,"
                    + " m.duration_ms, m.winner_team, m.end_reason, me.team, me.rating_before, me.rating_after, p.name,"
                    + " m.mode"
                    + " FROM " + matchPlayers + " me JOIN " + matches + " m ON m.id = me.match_id"
                    + " JOIN " + matchPlayers + " other ON other.match_id = me.match_id AND other.team <> me.team"
                    + " JOIN " + database.table("players") + " p ON p.uuid = other.player"
                    + " WHERE me.player = ? ORDER BY m.id DESC LIMIT ?")) {
                statement.setString(1, player.toString());
                // One row per opponent: a free for all of a big party has many.
                statement.setInt(2, limit * 16);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        String id = rows.getString(1);
                        HistoryEntry known = entries.get(id);
                        if (known != null) {
                            known.opponents().add(rows.getString(11));
                            continue;
                        }
                        if (entries.size() >= limit) {
                            break;
                        }
                        int winner = rows.getInt(6);
                        boolean draw = rows.wasNull();
                        String reason = rows.getString(7);
                        String result = "aborted".equals(reason) ? "aborted" : draw ? "draw"
                                : winner == rows.getInt(8) ? "win" : "loss";
                        int before = rows.getInt(9);
                        Integer ratingBefore = rows.wasNull() ? null : before;
                        int after = rows.getInt(10);
                        Integer ratingAfter = rows.wasNull() ? null : after;
                        List<String> opponents = new ArrayList<>();
                        opponents.add(rows.getString(11));
                        MatchMode mode = MatchMode.byId(rows.getString(12)).orElse(MatchMode.SOLO);
                        entries.put(id, new HistoryEntry(id, rows.getString(2), rows.getBoolean(3), mode,
                                rows.getLong(4), rows.getLong(5), result, reason, opponents, ratingBefore, ratingAfter));
                    }
                }
            }
            return List.copyOf(entries.values());
        });
    }

    /** A rating at a point in time: before the first ranked match of a season, then after each one. */
    public record RatingPoint(String kit, long at, int rating) {
    }

    /** A player's ranked ratings of a season over time, per kit in order (for the rating chart). */
    public CompletableFuture<List<RatingPoint>> ratingHistory(UUID player, int season) {
        return database.supplyAsync(connection -> {
            List<RatingPoint> points = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT m.kit, m.started_at, m.ended_at,"
                    + " mp.rating_before, mp.rating_after FROM " + matchPlayers + " mp JOIN " + matches
                    + " m ON m.id = mp.match_id WHERE mp.player = ? AND m.ranked = ? AND m.season = ?"
                    + " AND mp.rating_after IS NOT NULL ORDER BY m.ended_at, m.id LIMIT 5000")) {
                statement.setString(1, player.toString());
                statement.setBoolean(2, true);
                statement.setInt(3, season);
                Set<String> started = new HashSet<>();
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        String kit = rows.getString(1);
                        int before = rows.getInt(4);
                        if (!rows.wasNull() && started.add(kit)) {
                            points.add(new RatingPoint(kit, rows.getLong(2), before));
                        }
                        points.add(new RatingPoint(kit, rows.getLong(3), rows.getInt(5)));
                    }
                }
            }
            return points;
        });
    }

    /**
     * A match two players fought against each other.
     *
     * @param result win, loss, draw or aborted – from the first player's view
     */
    public record VersusMatch(String matchId, String kit, MatchMode mode, boolean ranked, long endedAt,
                              long durationMillis, String result) {
    }

    /** Matches in which the two players were on opposite teams, newest first. */
    public CompletableFuture<List<VersusMatch>> versus(UUID first, UUID second, int limit) {
        return database.supplyAsync(connection -> {
            List<VersusMatch> found = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT m.id, m.kit, m.mode, m.ranked,"
                    + " m.ended_at, m.duration_ms, m.winner_team, m.end_reason, a.team FROM " + matches + " m"
                    + " JOIN " + matchPlayers + " a ON a.match_id = m.id AND a.player = ?"
                    + " JOIN " + matchPlayers + " b ON b.match_id = m.id AND b.player = ? AND b.team <> a.team"
                    + " ORDER BY m.ended_at DESC, m.id DESC LIMIT ?")) {
                statement.setString(1, first.toString());
                statement.setString(2, second.toString());
                statement.setInt(3, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        int winner = rows.getInt(7);
                        boolean draw = rows.wasNull();
                        String reason = rows.getString(8);
                        String result = "aborted".equals(reason) ? "aborted" : draw ? "draw"
                                : winner == rows.getInt(9) ? "win" : "loss";
                        found.add(new VersusMatch(rows.getString(1), rows.getString(2),
                                MatchMode.byId(rows.getString(3)).orElse(MatchMode.SOLO), rows.getBoolean(4),
                                rows.getLong(5), rows.getLong(6), result));
                    }
                }
            }
            return found;
        });
    }

    /** A ranked game between two players, for the repeated-opponent protection. */
    public record RankedPair(UUID first, UUID second, long endedAt) {
    }

    /** Ranked 1v1 games that ended after {@code since}, oldest first. */
    public CompletableFuture<List<RankedPair>> rankedPairsSince(long since) {
        return database.supplyAsync(connection -> {
            List<RankedPair> pairs = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT a.player, b.player, m.ended_at FROM "
                    + matches + " m JOIN " + matchPlayers + " a ON a.match_id = m.id JOIN " + matchPlayers
                    + " b ON b.match_id = m.id AND a.team < b.team WHERE m.ranked = ? AND m.ended_at > ?"
                    + " ORDER BY m.ended_at")) {
                statement.setBoolean(1, true);
                statement.setLong(2, since);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        pairs.add(new RankedPair(UUID.fromString(rows.getString(1)), UUID.fromString(rows.getString(2)),
                                rows.getLong(3)));
                    }
                }
            }
            return pairs;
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
