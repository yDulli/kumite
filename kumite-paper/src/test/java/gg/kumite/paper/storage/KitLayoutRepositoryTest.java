package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.TestLogs;
import gg.kumite.paper.storage.KitLayoutRepository.StoredLayout;
import gg.kumite.paper.util.BundledResources;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KitLayoutRepositoryTest {

    @TempDir
    Path dir;

    /** Save, overwrite, load, delete – also across a restart of the database. */
    static void exerciseRepository(Database database) {
        PlayerRepository players = new PlayerRepository(database);
        KitLayoutRepository layouts = new KitLayoutRepository(database, players);
        UUID player = UUID.randomUUID();

        // No players row yet: save must create it first to satisfy the foreign key.
        layouts.save(player, "Kumite", "nodebuff", new StoredLayout("1,0,2", "aaaa")).join();
        layouts.save(player, "Kumite", "nodebuff", new StoredLayout("2,1,0", "bbbb")).join();
        layouts.save(player, "Kumite", "sumo", new StoredLayout("0", "cccc")).join();
        players.recordJoin(player, "KumiteRenamed", 42).join();

        Map<String, StoredLayout> loaded = layouts.load(player).join();
        assertThat(loaded).containsOnly(
                Map.entry("nodebuff", new StoredLayout("2,1,0", "bbbb")),
                Map.entry("sumo", new StoredLayout("0", "cccc")));

        layouts.delete(player, "sumo").join();
        layouts.deleteKit("nodebuff").join();
        assertThat(layouts.load(player).join()).isEmpty();
        assertThat(layouts.load(UUID.randomUUID()).join()).isEmpty();
    }

    @Test
    void storesLayoutsInSqlite() throws SQLException {
        try (Database database = open()) {
            migrate(database);
            exerciseRepository(database);
        }
    }

    @Test
    void layoutsSurviveARestart() throws SQLException {
        UUID player = UUID.randomUUID();
        try (Database database = open()) {
            migrate(database);
            new KitLayoutRepository(database, new PlayerRepository(database))
                    .save(player, "Kumite", "nodebuff", new StoredLayout("3,2,1", "rev1")).join();
        }
        try (Database database = open()) {
            migrate(database);
            assertThat(new KitLayoutRepository(database, new PlayerRepository(database)).load(player).join())
                    .containsEntry("nodebuff", new StoredLayout("3,2,1", "rev1"));
        }
    }

    private Database open() throws SQLException {
        return Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"), "localhost", 3306,
                "kumite", "kumite", "", "kumite_", Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))), TestLogs.capturing(new ArrayList<>()));
    }

    private static void migrate(Database database) throws SQLException {
        BundledResources resources = new BundledResources(KitLayoutRepositoryTest.class.getClassLoader());
        MigrationRunner runner = new MigrationRunner(database.dialect(), "kumite_", resources::read,
                TestLogs.capturing(new ArrayList<>()));
        database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
    }
}
