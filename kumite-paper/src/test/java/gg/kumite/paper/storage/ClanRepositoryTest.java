package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanColor;
import gg.kumite.core.clan.ClanMember;
import gg.kumite.core.clan.ClanRecord;
import gg.kumite.core.clan.ClanRole;
import gg.kumite.core.clan.ClanWarTally;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.rating.RatingRules;
import gg.kumite.core.rating.SoftReset;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.util.BundledResources;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClanRepositoryTest {

    @TempDir
    Path dir;

    /** Founding, members, roles, a war and disbanding. Shared with the MySQL/MariaDB test. */
    static void exerciseRepository(Database database) {
        ClanRepository clans = new ClanRepository(database, new PlayerRepository(database));
        UUID leader = UUID.randomUUID();
        UUID officer = UUID.randomUUID();
        UUID rival = UUID.randomUUID();

        Clan kumite = ((ClanRepository.Created.Done) clans.create("KMT", "Kumite Bots", leader, "Leader", 1_000).join())
                .clan();
        assertThat(kumite.leader().player()).isEqualTo(leader);
        // Tag and name are unique regardless of case.
        assertThat(clans.create("kmt", "Other", rival, "Rival", 1_100).join()).isInstanceOf(ClanRepository.Created.TagTaken.class);
        assertThat(clans.create("OTH", "KUMITE BOTS", rival, "Rival", 1_100).join())
                .isInstanceOf(ClanRepository.Created.NameTaken.class);
        Clan rivals = ((ClanRepository.Created.Done) clans.create("RVL", "Rivals", rival, "Rival", 1_200).join()).clan();

        clans.addMember(kumite.id(), new ClanMember(officer, "Officer", ClanRole.MEMBER, 2_000)).join();
        clans.setRole(officer, ClanRole.OFFICER).join();
        clans.transfer(leader, officer).join();
        Clan loaded = clans.loadAll().join().stream().filter(clan -> clan.id() == kumite.id()).findFirst().orElseThrow();
        assertThat(loaded.tag()).isEqualTo("KMT");
        assertThat(loaded.leader().player()).isEqualTo(officer);
        assertThat(loaded.member(leader).orElseThrow().role()).isEqualTo(ClanRole.OFFICER);
        assertThat(loaded.member(officer).orElseThrow().name()).isEqualTo("Officer");

        // A war: the record and both clans' standing together.
        ClanRecord first = ClanRecord.NEW.after(1016, ClanWarTally.Outcome.FIRST, true);
        ClanRecord second = ClanRecord.NEW.after(984, ClanWarTally.Outcome.FIRST, false);
        ClanWarRecord war = new ClanWarRecord("01J8Z3K9Q7W5X2V4B6N8M0P1W1", kumite.id(), "KMT", "Kumite Bots", rivals.id(),
                "RVL", "Rivals", "sumo", 2, 0, ClanWarTally.Outcome.FIRST, 1000, 1016, 1000, 984, 5_000, 65_000,
                List.of(new ClanWarRecord.Duel("01J8Z3K9Q7W5X2V4B6N8M0P1D1", officer, "Officer", rival, "Rival",
                        ClanWarTally.Duel.FIRST)));
        clans.saveWar(war, first, second).join();
        assertThat(clans.wars(rivals.id(), 10).join()).singleElement().satisfies(stored -> {
            assertThat(stored.outcome()).isEqualTo(ClanWarTally.Outcome.FIRST);
            assertThat(stored.secondRatingAfter()).isCloseTo(984, within(1e-9));
            assertThat(stored.duels()).singleElement().extracting(ClanWarRecord.Duel::second).isEqualTo(rival);
        });
        Clan rated = clans.loadAll().join().stream().filter(clan -> clan.id() == rivals.id()).findFirst().orElseThrow();
        assertThat(rated.record()).isEqualTo(second);
        assertThat(rated.color()).isNull();
        // Arranged wars: earlier wars between the same two clans are counted (either side first).
        assertThat(clans.countWars(rivals.id(), kumite.id(), 60_000).join()).isEqualTo(1);
        assertThat(clans.countWars(kumite.id(), rivals.id(), 70_000).join()).isZero();

        clans.setColor(rivals.id(), ClanColor.GOLD).join();
        assertThat(clans.loadAll().join().stream().filter(clan -> clan.id() == rivals.id()).findFirst().orElseThrow()
                .color()).isEqualTo(ClanColor.GOLD);

        // Leaving and disbanding: the war stays readable without the clan.
        clans.removeMember(leader).join();
        clans.disband(kumite.id()).join();
        assertThat(clans.loadAll().join()).extracting(Clan::id).doesNotContain(kumite.id()).contains(rivals.id());
        assertThat(clans.wars(rivals.id(), 10).join()).singleElement()
                .satisfies(stored -> assertThat(stored.firstClan()).isNull());
        clans.disband(rivals.id()).join();
    }

    @Test
    void storesClansInSqlite() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            exerciseRepository(database);
        }
    }

    @Test
    void strengthUsesTheBestPlacedRatingOfEveryMember() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            RatingRepository ratings = new RatingRepository(database);
            PlayerRepository players = new PlayerRepository(database);
            ClanRepository clans = new ClanRepository(database, players);
            SeasonRepository seasons = new SeasonRepository(database, ratings);
            int season = seasons.start("Season 1", 1_000, null, SoftReset.DEFAULT, RatingRules.DEFAULT).join().season().id();
            UUID strong = UUID.randomUUID();
            UUID placing = UUID.randomUUID();
            Clan clan = ((ClanRepository.Created.Done) clans.create("STR", "Strong", strong, "Strong", 1_000).join()).clan();
            clans.addMember(clan.id(), new ClanMember(placing, "Placing", ClanRole.MEMBER, 1_000)).join();
            database.withConnection(connection -> {
                ratings.write(connection, strong, "nodebuff", season, rating(1800, 0));
                ratings.write(connection, strong, "sumo", season, rating(1650, 0));
                // Still in placement games: does not count.
                ratings.write(connection, placing, "nodebuff", season, rating(2100, 3));
                return null;
            });
            assertThat(clans.bestRatings(season).join()).isEqualTo(Map.of(clan.id(), List.of(1800.0)));
        }
    }

    private static PlayerRating rating(double value, int placementsLeft) {
        return new PlayerRating(value, 80, 0.06, 10, 5, 5, placementsLeft, value, 1_000);
    }

    private Database open() throws SQLException {
        return Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"), "localhost", 3306,
                "kumite", "kumite", "", "kumite_", Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))), TestLogs.capturing(new ArrayList<>()));
    }

    private static void migrate(Database database) throws SQLException {
        BundledResources resources = new BundledResources(ClanRepositoryTest.class.getClassLoader());
        MigrationRunner runner = new MigrationRunner(database.dialect(), "kumite_", resources::read,
                TestLogs.capturing(new ArrayList<>()));
        database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
    }
}
