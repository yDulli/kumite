package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.EndReason;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.rating.RatingRules;
import gg.kumite.core.rating.SoftReset;
import gg.kumite.core.stats.KitStats;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.util.BundledResources;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RankedRepositoryTest {

    /** Leaderboard queries with 10,000 rated players must stay fast (acceptance criterion of M3). */
    static final int LEADERBOARD_PLAYERS = 10_000;

    @TempDir
    Path dir;

    /** Seasons, soft reset, bundled match results, history. Shared with the MySQL/MariaDB test. */
    static void exerciseSeasonsAndResults(Database database) {
        RatingRepository ratings = new RatingRepository(database);
        StatsRepository stats = new StatsRepository(database);
        PlayerRepository players = new PlayerRepository(database);
        SeasonRepository seasons = new SeasonRepository(database, ratings);
        MatchRepository matches = new MatchRepository(database, players, ratings, stats);
        RatingRules rules = RatingRules.DEFAULT;
        UUID winner = UUID.randomUUID();
        UUID loser = UUID.randomUUID();

        Season first = seasons.start("Season 1", 1_000, null, SoftReset.DEFAULT, rules).join().season();
        assertThat(first.active()).isTrue();

        // A ranked match: record, both ratings and both players' stats in one transaction.
        PlayerRating winnerRating = new PlayerRating(1700, 80, 0.06, 20, 14, 6, 0, 1720, 5_000);
        PlayerRating loserRating = new PlayerRating(1450, 120, 0.06, 9, 3, 5, 0, 1500, 5_000);
        CombatStats.Summary summary = new CombatStats().summary();
        MatchRecord record = new MatchRecord("01J8Z3K9Q7W5X2V4B6N8M0P1S1", "nodebuff", "dojo", true, first.id(),
                4_000, 5_000, 0, EndReason.VICTORY, List.of(
                new MatchRecord.Participant(winner, "RankedWinner", 0, 1690, 1700, summary, 12, null),
                new MatchRecord.Participant(loser, "RankedLoser", 1, 1460, 1450, summary, 0, null)));
        matches.save(new MatchResult(record,
                List.of(new MatchResult.RatingWrite(winner, "nodebuff", first.id(), winnerRating),
                        new MatchResult.RatingWrite(loser, "nodebuff", first.id(), loserRating)),
                List.of(new MatchResult.StatsWrite(winner, "nodebuff", KitStats.Result.WIN, 1, 0),
                        new MatchResult.StatsWrite(loser, "nodebuff", KitStats.Result.LOSS, 0, 1)))).join();

        assertThat(ratings.load(winner, first.id()).join()).containsEntry("nodebuff", winnerRating);
        assertThat(stats.load(winner).join().get("nodebuff")).isEqualTo(new KitStats(1, 0, 0, 1, 0, 1, 1));
        assertThat(stats.load(loser).join().get("nodebuff")).isEqualTo(new KitStats(0, 1, 0, 0, 1, 0, 0));
        assertThat(ratings.top(first.id(), "nodebuff", 10).join()).extracting(RatingRepository.LeaderboardEntry::name)
                .containsExactly("RankedWinner", "RankedLoser");
        assertThat(ratings.position(first.id(), "nodebuff", 1450).join()).isEqualTo(2);

        List<MatchRepository.HistoryEntry> history = matches.history(loser, 10).join();
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().result()).isEqualTo("loss");
        assertThat(history.getFirst().opponents()).containsExactly("RankedWinner");
        assertThat(history.getFirst().ratingBefore()).isEqualTo(1460);
        assertThat(history.getFirst().ratingAfter()).isEqualTo(1450);
        // The server databases are shared with the other repository tests: only count this test's players.
        assertThat(matches.rankedPairsSince(0).join()).filteredOn(pair -> pair.first().equals(winner)
                || pair.second().equals(winner)).hasSize(1);
        assertThat(matches.rankedPairsSince(5_000).join()).filteredOn(pair -> pair.first().equals(winner)
                || pair.second().equals(winner)).isEmpty();
        assertThat(players.find("rAnKeDwInNeR").join()).get().extracting(PlayerRepository.KnownPlayer::uuid).isEqualTo(winner);

        // New season: ratings are copied soft-reset, the old season stays as it was.
        SeasonRepository.Started started = seasons.start("Season 2", 9_000, first, new SoftReset(0.5, 250), rules).join();
        Season second = started.season();
        assertThat(started.copiedRatings()).isEqualTo(2);
        assertThat(started.previous().active()).isFalse();
        PlayerRating reset = ratings.load(winner, second.id()).join().get("nodebuff");
        assertThat(reset.rating()).isCloseTo(1600, within(1e-9));
        assertThat(reset.deviation()).isEqualTo(250);
        assertThat(reset.placementsLeft()).isEqualTo(rules.placements());
        assertThat(ratings.top(second.id(), "nodebuff", 10).join()).isEmpty();
        assertThat(ratings.top(first.id(), "nodebuff", 10).join()).hasSize(2);

        List<Season> all = seasons.load().join();
        assertThat(all).extracting(Season::active).containsExactly(false, true);
        assertThat(all.getFirst().endsAt()).isEqualTo(9_000);
        assertThat(seasons.end(12_000).join()).isEqualTo(1);
        assertThat(seasons.load().join()).noneMatch(Season::active);
    }

    /**
     * Fills a season with {@value #LEADERBOARD_PLAYERS} rated players and measures the leaderboard queries.
     *
     * @return milliseconds of the slowest of the queries
     */
    static long measureLeaderboard(Database database) {
        RatingRepository ratings = new RatingRepository(database);
        PlayerRepository players = new PlayerRepository(database);
        Season season = new SeasonRepository(database, ratings)
                .start("Load test", 0, null, SoftReset.DEFAULT, RatingRules.DEFAULT).join().season();
        Random random = new Random(42);
        Map<UUID, PlayerRating> rows = new HashMap<>();
        List<CompletableFuture<Void>> joins = new ArrayList<>();
        for (int i = 0; i < LEADERBOARD_PLAYERS; i++) {
            UUID player = new UUID(7, i);
            joins.add(players.recordJoin(player, "P" + i, i));
            double rating = 1500 + random.nextGaussian() * 250;
            rows.put(player, new PlayerRating(rating, 60, 0.06, 30, 15, 15, i % 10 == 0 ? 2 : 0, rating, i));
        }
        CompletableFuture.allOf(joins.toArray(CompletableFuture[]::new)).join();
        ratings.writeAll(season.id(), "nodebuff", rows).join();

        long slowest = 0;
        for (int round = 0; round < 3; round++) {
            long started = System.nanoTime();
            List<RatingRepository.LeaderboardEntry> top = ratings.top(season.id(), "nodebuff", 100).join();
            slowest = Math.max(slowest, (System.nanoTime() - started) / 1_000_000);
            assertThat(top).hasSize(100);
            assertThat(top.getFirst().rating().rating()).isGreaterThanOrEqualTo(top.getLast().rating().rating());

            started = System.nanoTime();
            int position = ratings.position(season.id(), "nodebuff", top.get(49).rating().rating()).join();
            int placed = ratings.placed(season.id(), "nodebuff").join();
            slowest = Math.max(slowest, (System.nanoTime() - started) / 1_000_000);
            assertThat(position).isEqualTo(50);
            assertThat(placed).isEqualTo(LEADERBOARD_PLAYERS - LEADERBOARD_PLAYERS / 10);
        }
        return slowest;
    }

    @Test
    void seasonsRatingsAndResultsInSqlite() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            exerciseSeasonsAndResults(database);
        }
    }

    @Test
    void leaderboardOf10000PlayersIsFastInSqlite() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            long millis = measureLeaderboard(database);
            System.out.println("SQLite leaderboard with " + LEADERBOARD_PLAYERS + " players: slowest query " + millis + " ms");
            assertThat(millis).isLessThan(250);
        }
    }

    private Database open() throws SQLException {
        return Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"), "localhost", 3306,
                "kumite", "kumite", "", "kumite_", Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))), TestLogs.capturing(new ArrayList<>()));
    }

    private static void migrate(Database database) throws SQLException {
        BundledResources resources = new BundledResources(RankedRepositoryTest.class.getClassLoader());
        MigrationRunner runner = new MigrationRunner(database.dialect(), "kumite_", resources::read,
                TestLogs.capturing(new ArrayList<>()));
        database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
    }
}
