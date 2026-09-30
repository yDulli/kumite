package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.util.BundledResources;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mariadb.MariaDBContainer;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Runs the real migrations against MySQL and MariaDB through Kumite's own {@link Database}. Needs Docker; skipped
 * without it (always runs in CI).
 */
@Testcontainers(disabledWithoutDocker = true)
class ServerDatabaseMigrationTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Container
    private static final MariaDBContainer MARIADB = new MariaDBContainer("mariadb:11.4");

    private final List<String> logs = new ArrayList<>();
    private final KumiteLogger log = TestLogs.capturing(logs);

    @Test
    void migratesMySqlOnceAndSkipsOnSecondStart() throws SQLException {
        // MySQL 8 uses caching_sha2_password; without TLS the driver has to fetch the server's public key.
        verify(StorageType.MYSQL, MYSQL, Map.of("useSSL", "false", "allowPublicKeyRetrieval", "true"));
    }

    @Test
    void migratesMariaDbOnceAndSkipsOnSecondStart() throws SQLException {
        verify(StorageType.MARIADB, MARIADB, Map.of());
    }

    private void verify(StorageType type, JdbcDatabaseContainer<?> container, Map<String, String> properties)
            throws SQLException {
        StorageSettings settings = new StorageSettings(type, Path.of("unused.db"), container.getHost(),
                container.getMappedPort(3306), container.getDatabaseName(), container.getUsername(),
                container.getPassword(), "kumite_", properties,
                new StorageSettings.Pool(4, 1, Duration.ofSeconds(10), Duration.ofMinutes(30)));

        MigrationRunner.Result first = migrate(settings);
        MigrationRunner.Result second = migrate(settings);

        assertThat(first.applied()).isEqualTo(Migrations.ALL);
        assertThat(second.applied()).isEmpty();
        assertThat(second.schemaVersion()).isEqualTo(Migrations.ALL.getLast().version());
        try (Database database = Database.open(settings, log)) {
            assertThat(database.serverInfo()).containsIgnoringCase(type == StorageType.MYSQL ? "MySQL" : "MariaDB");
            boolean playersTable = database.withConnection(connection -> {
                try (ResultSet tables = connection.getMetaData().getTables(null, null, "kumite_players", null)) {
                    return tables.next();
                }
            });
            assertThat(playersTable).isTrue();
            KitLayoutRepositoryTest.exerciseRepository(database);
            MatchRepositoryTest.exerciseRepository(database);
            RankedRepositoryTest.exerciseSeasonsAndResults(database);
            ClanRepositoryTest.exerciseRepository(database);
            EventRepositoryTest.exerciseRepository(database);
            long millis = RankedRepositoryTest.measureLeaderboard(database);
            System.out.println(type + " leaderboard with " + RankedRepositoryTest.LEADERBOARD_PLAYERS
                    + " players: slowest query " + millis + " ms");
            assertThat(millis).isLessThan(250);
        }
        assertThat(logs).noneMatch(line -> line.startsWith("WARNING"));
    }

    private MigrationRunner.Result migrate(StorageSettings settings) throws SQLException {
        BundledResources resources = new BundledResources(getClass().getClassLoader());
        try (Database database = Database.open(settings, log)) {
            MigrationRunner runner = new MigrationRunner(database.dialect(), settings.tablePrefix(), resources::read, log);
            return database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
        }
    }
}
