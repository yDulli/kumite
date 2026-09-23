package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.util.BundledResources;
import java.io.FileNotFoundException;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MigrationRunnerTest {

    private static final Migration V1 = new Migration(1, "first");
    private static final Migration V2 = new Migration(2, "second");

    @TempDir
    Path dir;

    private final List<String> logs = new ArrayList<>();
    private final KumiteLogger log = TestLogs.capturing(logs);
    private final Map<String, String> sql = new HashMap<>();
    private Database database;

    @BeforeEach
    void setUp() throws SQLException {
        database = open("kumite_");
        sql.put(V1.resourcePath(SqlDialect.SQLITE), "CREATE TABLE {prefix}first (id INT PRIMARY KEY);");
        sql.put(V2.resourcePath(SqlDialect.SQLITE), """
                -- two statements in one file
                CREATE TABLE {prefix}second (id INT PRIMARY KEY);
                CREATE INDEX {prefix}idx_second ON {prefix}second (id);
                """);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    @Test
    void appliesBundledMigrationsOnFirstStartAndNothingOnSecondStart() throws SQLException {
        MigrationRunner.Result first = migrateBundled(database);
        database.close();
        database = open("kumite_");
        MigrationRunner.Result second = migrateBundled(database);

        assertThat(first.applied()).isEqualTo(Migrations.ALL);
        assertThat(second.applied()).isEmpty();
        assertThat(second.schemaVersion()).isEqualTo(Migrations.ALL.getLast().version());
        assertThat(historyRows()).isEqualTo(Migrations.ALL.size());
        assertThat(tableExists("kumite_players")).isTrue();
        assertThat(logs).noneMatch(line -> line.startsWith("WARNING"));
    }

    @Test
    void appliesOnlyMigrationsThatAreNew() throws SQLException {
        migrate(List.of(V1));

        MigrationRunner.Result result = migrate(List.of(V1, V2));

        assertThat(result.applied()).containsExactly(V2);
        assertThat(result.schemaVersion()).isEqualTo(2);
        assertThat(tableExists("kumite_second")).isTrue();
    }

    @Test
    void failedMigrationIsRolledBackAndNotRecorded() throws SQLException {
        migrate(List.of(V1));
        sql.put(V2.resourcePath(SqlDialect.SQLITE), """
                CREATE TABLE {prefix}second (id INT PRIMARY KEY);
                THIS IS NOT SQL;
                """);

        assertThatThrownBy(() -> migrate(List.of(V1, V2)))
                .isInstanceOf(MigrationRunner.MigrationException.class)
                .hasMessageContaining("V2 (second) failed");
        assertThat(tableExists("kumite_second")).isFalse();
        assertThat(historyRows()).isEqualTo(1);
    }

    @Test
    void warnsButContinuesWhenAnAppliedMigrationWasChanged() throws SQLException {
        migrate(List.of(V1));
        sql.put(V1.resourcePath(SqlDialect.SQLITE), "CREATE TABLE {prefix}first (id BIGINT PRIMARY KEY);");

        MigrationRunner.Result result = migrate(List.of(V1));

        assertThat(result.applied()).isEmpty();
        assertThat(logs).anyMatch(line -> line.startsWith("WARNING") && line.contains("V1 (first) was changed"));
    }

    @Test
    void refusesADatabaseThatIsNewerThanThisBuild() throws SQLException {
        migrate(List.of(V1, V2));

        assertThatThrownBy(() -> migrate(List.of(V1)))
                .isInstanceOf(MigrationRunner.MigrationException.class)
                .hasMessageContaining("newer than this Kumite build");
    }

    @Test
    void usesTheConfiguredTablePrefix() throws SQLException {
        database.close();
        database = open("dojo_");

        database.withConnection(connection ->
                new MigrationRunner(SqlDialect.SQLITE, "dojo_", this::read, log).migrate(connection, List.of(V1)));

        assertThat(tableExists("dojo_first")).isTrue();
        assertThat(tableExists("dojo_schema_migrations")).isTrue();
    }

    @Test
    void failsClearlyWhenAMigrationFileIsMissing() {
        Migration missing = new Migration(3, "missing");

        assertThatThrownBy(() -> migrate(List.of(missing)))
                .isInstanceOf(MigrationRunner.MigrationException.class)
                .hasMessageContaining("db/migration/sqlite/V3__missing.sql");
    }

    @Test
    void splitsStatementsAndIgnoresComments() {
        assertThat(MigrationRunner.statements("""
                -- comment
                CREATE TABLE a (
                    id INT
                );

                CREATE INDEX b ON a (id);
                INSERT INTO a VALUES (1)
                """)).containsExactly("CREATE TABLE a (\n    id INT\n)", "CREATE INDEX b ON a (id)", "INSERT INTO a VALUES (1)");
    }

    private MigrationRunner.Result migrate(List<Migration> migrations) throws SQLException {
        return database.withConnection(connection ->
                new MigrationRunner(SqlDialect.SQLITE, "kumite_", this::read, log).migrate(connection, migrations));
    }

    private MigrationRunner.Result migrateBundled(Database target) throws SQLException {
        BundledResources resources = new BundledResources(getClass().getClassLoader());
        return target.withConnection(connection ->
                new MigrationRunner(target.dialect(), "kumite_", resources::read, log).migrate(connection, Migrations.ALL));
    }

    private String read(String path) throws FileNotFoundException {
        String text = sql.get(path);
        if (text == null) {
            throw new FileNotFoundException(path);
        }
        return text;
    }

    private boolean tableExists(String name) throws SQLException {
        return database.withConnection(connection -> {
            try (ResultSet tables = connection.getMetaData().getTables(null, null, name, null)) {
                return tables.next();
            }
        });
    }

    private int historyRows() throws SQLException {
        return database.withConnection(connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM kumite_schema_migrations")) {
                rows.next();
                return rows.getInt(1);
            }
        });
    }

    private Database open(String prefix) throws SQLException {
        return Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"), "localhost", 3306,
                "kumite", "kumite", "", prefix, Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))), log);
    }
}
