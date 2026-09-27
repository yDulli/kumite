package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.EndReason;
import gg.kumite.core.match.MatchMode;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.util.BundledResources;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MatchRepositoryTest {

    @TempDir
    Path dir;

    /** Stores a won and a drawn match and reads a participant back. Shared with the MySQL/MariaDB test. */
    static void exerciseRepository(Database database) throws SQLException {
        MatchRepository matches = new MatchRepository(database, new PlayerRepository(database), new RatingRepository(database),
                new StatsRepository(database));
        UUID winner = UUID.randomUUID();
        UUID loser = UUID.randomUUID();
        CombatStats stats = new CombatStats();
        stats.meleeHit(3.5, true);
        stats.potionThrown();
        CombatStats.Summary summary = stats.summary();
        byte[] inventory = {1, 2, 3, 4};

        // Neither player has a players row yet: the save must create them for the foreign keys.
        matches.save(new MatchRecord("01J8Z3K9Q7W5X2V4B6N8M0P1R3", "nodebuff", "dojo", false, null, 1_000, 61_500,
                0, EndReason.VICTORY, List.of(
                new MatchRecord.Participant(winner, "Winner", 0, null, null, summary, 13.25, inventory),
                new MatchRecord.Participant(loser, "Loser", 1, null, null, new CombatStats().summary(), 0, null))))
                .join();
        matches.save(new MatchRecord("01J8Z3K9Q7W5X2V4B6N8M0P1R4", "sumo", "sumo", false, null, 2_000, 602_000,
                null, EndReason.TIMEOUT, List.of(
                new MatchRecord.Participant(winner, "Winner", 0, null, null, summary, 20, null),
                new MatchRecord.Participant(loser, "Loser", 1, null, null, summary, 20, null))))
                .join();

        UUID third = UUID.randomUUID();
        matches.save(new MatchRecord("01J8Z3K9Q7W5X2V4B6N8M0P1R9", "sumo", "sumo", false, MatchMode.FFA, null, 3_000,
                63_000, 0, EndReason.VICTORY, List.of(
                new MatchRecord.Participant(winner, "Winner", 0, null, null, summary, 20, null),
                new MatchRecord.Participant(loser, "Loser", 1, null, null, summary, 0, null),
                new MatchRecord.Participant(third, "Third", 2, null, null, summary, 0, null))))
                .join();
        List<MatchRepository.HistoryEntry> history = matches.history(winner, 5).join();
        assertThat(history).extracting(MatchRepository.HistoryEntry::mode)
                .containsExactly(MatchMode.FFA, MatchMode.SOLO, MatchMode.SOLO);
        assertThat(history.getFirst().opponents()).containsExactlyInAnyOrder("Loser", "Third");
        assertThat(history.getFirst().result()).isEqualTo("win");

        assertThat(matches.count().join()).isEqualTo(3);
        MatchRepository.StoredParticipant stored = matches.participant("01J8Z3K9Q7W5X2V4B6N8M0P1R3", winner).join()
                .orElseThrow();
        assertThat(stored.name()).isEqualTo("Winner");
        assertThat(stored.kit()).isEqualTo("nodebuff");
        assertThat(stored.stats()).isEqualTo(summary);
        assertThat(stored.health()).isEqualTo(13.3);
        assertThat(stored.finalInventory()).containsExactly(inventory);
        assertThat(matches.participant("01J8Z3K9Q7W5X2V4B6N8M0P1R3", UUID.randomUUID()).join()).isEmpty();

        MatchRepository.StoredMatch page = matches.find("01J8Z3K9Q7W5X2V4B6N8M0P1R9").join().orElseThrow();
        assertThat(page.mode()).isEqualTo(MatchMode.FFA);
        assertThat(page.kit()).isEqualTo("sumo");
        assertThat(page.winnerTeam()).isZero();
        assertThat(page.durationMillis()).isEqualTo(60_000);
        assertThat(page.players()).extracting(MatchRepository.StoredPlayer::name).containsExactly("Winner", "Loser", "Third");
        assertThat(page.players().getFirst().stats()).isEqualTo(summary);
        assertThat(page.players().getFirst().health()).isEqualTo(20);
        assertThat(matches.find("01J8Z3K9Q7W5X2V4B6N8M0P1R4").join().orElseThrow().winnerTeam()).isNull();
        assertThat(matches.find("01J8Z3K9Q7W5X2V4B6N8M0P1ZZ").join()).isEmpty();

        // Head to head, newest first: the draw ended last, Winner won the other two.
        List<MatchRepository.VersusMatch> duels = matches.versus(winner, loser, 10).join();
        assertThat(duels).extracting(MatchRepository.VersusMatch::result).containsExactly("draw", "win", "win");
        assertThat(matches.versus(loser, winner, 10).join()).extracting(MatchRepository.VersusMatch::result)
                .containsExactly("draw", "loss", "loss");
        assertThat(matches.versus(winner, UUID.randomUUID(), 10).join()).isEmpty();

        // Rating history: a ranked match in season 7 gives the rating before and after.
        matches.save(new MatchRecord("01J8Z3K9Q7W5X2V4B6N8M0P1S0", "nodebuff", "dojo", true, 7, 4_000, 64_000, 0,
                EndReason.VICTORY, List.of(
                new MatchRecord.Participant(winner, "Winner", 0, 1500, 1520, summary, 20, null),
                new MatchRecord.Participant(loser, "Loser", 1, 1500, 1480, summary, 0, null)))).join();
        assertThat(matches.ratingHistory(winner, 7).join()).containsExactly(
                new MatchRepository.RatingPoint("nodebuff", 4_000, 1500),
                new MatchRepository.RatingPoint("nodebuff", 64_000, 1520));
        assertThat(matches.ratingHistory(winner, 8).join()).isEmpty();

        String table = database.table("matches");
        database.withConnection(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT winner_team, end_reason, duration_ms FROM " + table + " WHERE id = ?")) {
                statement.setString(1, "01J8Z3K9Q7W5X2V4B6N8M0P1R4");
                try (ResultSet rows = statement.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    rows.getInt(1);
                    assertThat(rows.wasNull()).isTrue();
                    assertThat(rows.getString(2)).isEqualTo("timeout");
                    assertThat(rows.getLong(3)).isEqualTo(600_000);
                }
            }
            return null;
        });
    }

    @Test
    void storesMatchesInSqlite() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            exerciseRepository(database);
        }
    }

    @Test
    void aFailedSaveLeavesNothingBehind() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            MatchRepository matches = new MatchRepository(database, new PlayerRepository(database), new RatingRepository(database),
                new StatsRepository(database));
            UUID player = UUID.randomUUID();
            MatchRecord.Participant participant = new MatchRecord.Participant(player, "Twice", 0, null, null,
                    new CombatStats().summary(), 20, null);
            // The same player twice violates the primary key of match_players: the whole match must roll back.
            MatchRecord broken = new MatchRecord("01J8Z3K9Q7W5X2V4B6N8M0P1R5", "sumo", "sumo", false, null, 0, 1, null,
                    EndReason.ABORTED, List.of(participant, participant));

            assertThat(matches.save(broken)).failsWithin(Duration.ofSeconds(5));
            assertThat(matches.count().join()).isZero();
        }
    }

    private Database open() throws SQLException {
        return Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"), "localhost", 3306,
                "kumite", "kumite", "", "kumite_", Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))), TestLogs.capturing(new ArrayList<>()));
    }

    private static void migrate(Database database) throws SQLException {
        BundledResources resources = new BundledResources(MatchRepositoryTest.class.getClassLoader());
        MigrationRunner runner = new MigrationRunner(database.dialect(), "kumite_", resources::read,
                TestLogs.capturing(new ArrayList<>()));
        database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
    }
}
