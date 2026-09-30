package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;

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

class EventRepositoryTest {

    @TempDir
    Path dir;

    /** Saving, finding and listing events. Shared with the MySQL/MariaDB test. */
    static void exerciseRepository(Database database) {
        EventRepository events = new EventRepository(database);
        UUID winner = UUID.randomUUID();
        String older = "01J8Z3K9Q7W5X2V4B6N8M0P1E1";
        String newer = "01J8Z3K9Q7W5X2V4B6N8M0P1E2";
        String data = "{\"rounds\":[[]]}" + " ".repeat(70_000);
        events.save(new EventRepository.StoredEvent(older, "sumo", "sumo", "Host", 1_000, 2_000, 4, null, null, "{}"))
                .join();
        events.save(new EventRepository.StoredEvent(newer, "tournament", "nodebuff", "Host", 3_000, 9_000, 16, winner,
                "Champion", data)).join();

        EventRepository.StoredEvent found = events.find(newer).join().orElseThrow();
        assertThat(found.winner()).isEqualTo(winner);
        assertThat(found.winnerName()).isEqualTo("Champion");
        assertThat(found.players()).isEqualTo(16);
        // Big brackets fit (more than a MySQL TEXT holds).
        assertThat(found.data()).hasSize(data.length());
        assertThat(events.find(older).join().orElseThrow().winner()).isNull();
        assertThat(events.find("01J8Z3K9Q7W5X2V4B6N8M0P1E3").join()).isEmpty();

        List<String> recent = events.recent(10).join().stream().map(EventRepository.StoredEvent::id)
                .filter(id -> id.equals(older) || id.equals(newer)).toList();
        assertThat(recent).containsExactly(newer, older);
    }

    @Test
    void storesEventsInSqlite() throws SQLException {
        try (Database database = Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"),
                "localhost", 3306, "kumite", "kumite", "", "kumite_", Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))),
                TestLogs.capturing(new ArrayList<>()))) {
            BundledResources resources = new BundledResources(EventRepositoryTest.class.getClassLoader());
            MigrationRunner runner = new MigrationRunner(database.dialect(), "kumite_", resources::read,
                    TestLogs.capturing(new ArrayList<>()));
            database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
            exerciseRepository(database);
        }
    }
}
