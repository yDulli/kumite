package gg.kumite.paper.storage;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.player.PlayerSettings;
import gg.kumite.core.player.PlayerSettings.Toggle;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.util.BundledResources;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsRepositoryTest {

    @TempDir
    Path dir;

    @Test
    void jsonRoundTripAndDefaultsForMissingFields() {
        PlayerSettings settings = PlayerSettings.DEFAULT.with(Toggle.SCOREBOARD, false).withTrim("nodebuff", "rib:gold");

        assertThat(SettingsRepository.decode(SettingsRepository.encode(settings), PlayerSettings.DEFAULT))
                .isEqualTo(settings);
        // Stored by an older version without "show-players": the default applies.
        PlayerSettings old = SettingsRepository.decode("{\"duel-requests\":false}", PlayerSettings.DEFAULT);
        assertThat(old.duelRequests()).isFalse();
        assertThat(old.showPlayers()).isTrue();
        assertThat(SettingsRepository.decode("not json", PlayerSettings.DEFAULT)).isEqualTo(PlayerSettings.DEFAULT);
        assertThat(SettingsRepository.decode(null, PlayerSettings.DEFAULT)).isEqualTo(PlayerSettings.DEFAULT);
    }

    @Test
    void savedSettingsAreLoadedAgain() throws SQLException {
        try (Database database = Database.open(new StorageSettings(StorageType.SQLITE, dir.resolve("kumite.db"),
                "localhost", 3306, "kumite", "kumite", "", "kumite_", Map.of(),
                new StorageSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(30))),
                TestLogs.capturing(new ArrayList<>()))) {
            BundledResources resources = new BundledResources(getClass().getClassLoader());
            MigrationRunner runner = new MigrationRunner(database.dialect(), "kumite_", resources::read,
                    TestLogs.capturing(new ArrayList<>()));
            database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
            SettingsRepository repository = new SettingsRepository(database, new PlayerRepository(database));
            UUID player = UUID.randomUUID();

            assertThat(repository.load(player, PlayerSettings.DEFAULT).join()).isEqualTo(PlayerSettings.DEFAULT);
            // No players row yet: saving creates it.
            PlayerSettings changed = PlayerSettings.DEFAULT.with(Toggle.DUEL_REQUESTS, false);
            repository.save(player, "Settler", changed).join();
            assertThat(repository.load(player, PlayerSettings.DEFAULT).join()).isEqualTo(changed);
        }
    }
}
