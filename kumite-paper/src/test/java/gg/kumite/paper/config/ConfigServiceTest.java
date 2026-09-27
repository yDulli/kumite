package gg.kumite.paper.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.TestLogs;
import gg.kumite.paper.storage.StorageType;
import gg.kumite.paper.util.BundledResources;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigServiceTest {

    @TempDir
    Path dir;

    private final List<String> logs = new ArrayList<>();
    private final KumiteLogger log = TestLogs.capturing(logs);
    private final BundledResources resources = new BundledResources(getClass().getClassLoader());

    @Test
    void firstStartCreatesAllFilesWithDefaults() throws Exception {
        LoadedConfig loaded = service().load();
        KumiteConfig config = loaded.config();

        assertThat(dir.resolve("config.yml")).hasContent(resources.read("config.yml"));
        assertThat(dir.resolve("messages/en.yml")).exists();
        assertThat(dir.resolve("messages/de.yml")).exists();
        assertThat(loaded.warnings()).isEmpty();
        assertThat(config.language()).isEqualTo("en");
        assertThat(config.theme()).isEqualTo(Theme.DEFAULT);
        assertThat(config.storage().type()).isEqualTo(StorageType.SQLITE);
        assertThat(config.storage().sqliteFile()).isEqualTo(dir.resolve("kumite.db"));
        assertThat(config.storage().tablePrefix()).isEqualTo("kumite_");
        assertThat(config.storage().pool().connectionTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(config.debug().enabled()).isFalse();
        assertThat(config.debug().active()).isEmpty();
        assertThat(loaded.messages().language()).isEqualTo("en");
        assertThat(dir.resolve("knockback.yml")).exists();
        assertThat(loaded.knockback()).containsOnlyKeys("default", "sumo");
        assertThat(loaded.knockback().get("sumo").vertical()).isEqualTo(0.85);
        assertThat(config.arenas().tickBudget()).isEqualTo(Duration.ofMillis(3));
        assertThat(config.arenas().slotSpacing()).isEqualTo(256);
        assertThat(config.arenas().maxArenaWidth()).isEqualTo(128);
        assertThat(config.arenas().viewDistance()).isEqualTo(6);
        assertThat(config.arenas().simulationDistance()).isEqualTo(4);
        assertThat(config.arenas().idleRelease()).isEqualTo(Duration.ofMinutes(10));
        assertThat(config.clans().nameTag()).isTrue();
        assertThat(config.clans().repeatWindow()).isEqualTo(Duration.ofHours(24));
        assertThat(config.lobby()).isEqualTo(LobbySettings.DEFAULT);
        assertThat(config.chat()).isEqualTo(ChatSettings.DEFAULT);
        assertThat(config.bots()).isEqualTo(BotSettings.DEFAULT);
        assertThat(config.bots().difficulties()).containsOnlyKeys("easy", "medium", "hard", "expert");
    }

    @Test
    void brokenBotDifficultiesAreSkippedAndOwnOnesAreKept() throws Exception {
        service().load();
        replaceInConfig("accuracy: 0.6, speed: 0.2,", "accuracy: 0.6, speed: 0,");
        replaceInConfig("    expert: {", "    sweaty: { reach: 3.1, charge: 0.7 }\n    expert: {");

        LoadedConfig loaded = service().load();

        assertThat(loaded.warnings()).singleElement().asString().contains("bots.difficulties.easy");
        assertThat(loaded.config().bots().difficulties()).containsOnlyKeys("medium", "hard", "sweaty", "expert");
        assertThat(loaded.config().bots().difficulty("sweaty").charge()).isEqualTo(0.7);
        // Deleted difficulties stay deleted after the next start.
        assertThat(service().load().config().bots().difficulties()).doesNotContainKey("easy");
    }

    @Test
    void arenaViewDistanceKeepsTheServersOrUsesAtLeastTwo() throws Exception {
        service().load();
        replaceInConfig("  view-distance: 6", "  view-distance: 0");
        assertThat(service().load().config().arenas().viewDistance()).isZero();
        replaceInConfig("  view-distance: 0", "  view-distance: 1");
        assertThat(service().load().config().arenas().viewDistance()).isEqualTo(2);
        replaceInConfig("  view-distance: 1", "  view-distance: 99");
        LoadedConfig loaded = service().load();
        assertThat(loaded.config().arenas().viewDistance()).isEqualTo(6);
        assertThat(loaded.warnings()).singleElement().asString().contains("arenas.view-distance");
    }

    @Test
    void knockbackProfilesTheUserRemovedStayRemovedAndDefaultIsGuaranteed() throws Exception {
        service().load();
        write("knockback.yml", """
                profiles:
                  sumo: { horizontal: 0.5, vertical: 0.5, sprint-bonus: 1.0 }
                  broken: { horizontal: 9 }
                """);

        LoadedConfig loaded = service().load();

        assertThat(loaded.knockback()).containsOnlyKeys("default", "sumo");
        assertThat(loaded.warnings()).hasSize(2);
        assertThat(read("knockback.yml")).doesNotContain("default:");
    }

    /** Acceptance criterion M0: an option that is new after an update is added without changing existing values. */
    @Test
    void addsOptionMissingAfterAnUpdateWithoutChangingExistingValues() throws Exception {
        String bundled = resources.read("config.yml");
        // An older config.yml: the debug section did not exist yet, the admin changed values and added a comment.
        String old = bundled.substring(0, bundled.indexOf("# Extra console output"))
                .replace("language: en", "language: de # Deutsch, bitte")
                .replace("maximum-pool-size: 8", "maximum-pool-size: 12");
        write("config.yml", old);

        LoadedConfig loaded = service().load();
        String updated = read("config.yml");

        assertThat(logs).contains("INFO: config.yml: added 1 new option(s): debug");
        assertThat(updated)
                .contains("language: de # Deutsch, bitte")
                .contains("maximum-pool-size: 12")
                .contains("# Extra console output for troubleshooting.")
                .contains("debug:\n  # Enable debug output on startup.\n  enabled: false");
        // Everything the admin had stays exactly as it was; the new section comes after it.
        assertThat(updated).startsWith(old.stripTrailing());
        assertThat(withoutLines(updated.substring(old.stripTrailing().length()),
                bundled.substring(bundled.indexOf("# Extra console output")))).isEmpty();
        assertThat(loaded.config().language()).isEqualTo("de");
        assertThat(loaded.config().storage().pool().maximumPoolSize()).isEqualTo(12);
        assertThat(loaded.config().debug().categories()).containsExactlyInAnyOrder(DebugCategory.values());

        service().load();
        assertThat(read("config.yml")).isEqualTo(updated);
    }

    @Test
    void addsMissingMessagesToTheLanguageFile() throws Exception {
        service().load();
        String german = read("messages/de.yml");
        write("messages/de.yml", german.substring(0, german.indexOf("  debug:")));
        replaceInConfig("language: en", "language: de");

        LoadedConfig loaded = service().load();

        assertThat(loaded.warnings()).isEmpty();
        assertThat(read("messages/de.yml")).isEqualTo(german);
    }

    @Test
    void invalidYamlFailsWithItsPosition() throws IOException {
        write("config.yml", "language: en\ntheme:\n  primary: \"#E5484D\n  accent: x\n");

        assertThatThrownBy(() -> service().load())
                .isInstanceOf(ConfigException.class)
                .hasMessageStartingWith("config.yml is not valid YAML")
                .hasMessageContaining("line");
        assertThat(read("config.yml")).startsWith("language: en\ntheme:");
    }

    @Test
    void invalidValuesFallBackToDefaultsWithWarnings() throws Exception {
        service().load();
        replaceInConfig("primary: \"#E5484D\"", "primary: red");
        replaceInConfig("connection-timeout: 10s", "connection-timeout: soon");
        replaceInConfig("maximum-pool-size: 8", "maximum-pool-size: 0");
        replaceInConfig("categories: [all]", "categories: [storage, nonsense]");

        LoadedConfig loaded = service().load();

        assertThat(loaded.warnings()).hasSize(4);
        assertThat(loaded.config().theme().primary()).isEqualTo(Theme.DEFAULT.primary());
        assertThat(loaded.config().storage().pool().connectionTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(loaded.config().storage().pool().maximumPoolSize()).isEqualTo(8);
        assertThat(loaded.config().debug().categories()).containsExactly(DebugCategory.STORAGE);
    }

    @Test
    void invalidStorageTypeStopsLoading() throws Exception {
        service().load();
        replaceInConfig("type: sqlite", "type: postgres");

        assertThatThrownBy(() -> service().load())
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("storage.type 'postgres'");
    }

    @Test
    void customLanguageUsesEnglishAsDefaults() throws Exception {
        service().load();
        replaceInConfig("language: en", "language: fr");
        write("messages/fr.yml", "prefix: \"<primary>KUMITE</primary> \"\n");

        LoadedConfig loaded = service().load();

        assertThat(loaded.warnings()).isEmpty();
        assertThat(loaded.messages().language()).isEqualTo("fr");
        assertThat(read("messages/fr.yml")).startsWith("prefix: \"<primary>KUMITE</primary> \"\n").contains("version: |-");
    }

    @Test
    void unknownLanguageFallsBackToEnglish() throws Exception {
        service().load();
        replaceInConfig("language: en", "language: xx");

        LoadedConfig loaded = service().load();

        assertThat(loaded.warnings()).singleElement().asString().contains("language 'xx'");
        assertThat(loaded.messages().language()).isEqualTo("en");
    }

    /** Texts, layouts and hotbar states the admin never changed get the new default; changed ones stay. */
    @Test
    void unchangedOldDefaultsAreBroughtUpToDate() throws Exception {
        service().load();
        // Before M7 the lobby hotbar had no live item; before M9 the chat format had no clan tag.
        String hotbar = read("hotbar.yml");
        String liveLine = hotbar.lines().filter(line -> line.contains("live:")).findFirst().orElseThrow();
        write("hotbar.yml", hotbar.replace(liveLine + "\n", ""));
        String messages = read("messages/en.yml");
        write("messages/en.yml", messages
                .replace("format: \"<rank><clan><player> <dark_gray>»</dark_gray> <message>\"",
                        "format: \"<rank><player> <dark_gray>»</dark_gray> <message>\"")
                .replace("join: \"<dark_gray>[</dark_gray><success>+</success><dark_gray>]</dark_gray> <text><player></text>\"",
                        "join: \"<success>Welcome back, <player>!</success>\""));

        LoadedConfig loaded = service().load();

        assertThat(read("hotbar.yml")).contains(liveLine);
        assertThat(read("messages/en.yml")).contains("format: \"<rank><clan><player> <dark_gray>»</dark_gray> <message>\"")
                .contains("join: \"<success>Welcome back, <player>!</success>\"");
        assertThat(logs).anyMatch(line -> line.contains("hotbar.yml: brought 1 unchanged default(s) up to date: lobby"))
                .anyMatch(line -> line.contains("messages/en.yml: brought 1 unchanged default(s) up to date: chat.format"));
        assertThat(loaded.hotbar().items().get(HotbarSettings.State.LOBBY)).hasSize(7);
    }

    private ConfigService service() {
        return new ConfigService(dir, resources, log);
    }

    private void replaceInConfig(String from, String to) throws IOException {
        String text = read("config.yml");
        assertThat(text).contains(from);
        write("config.yml", text.replace(from, to));
    }

    private String read(String file) throws IOException {
        return Files.readString(dir.resolve(file), StandardCharsets.UTF_8);
    }

    private void write(String file, String text) throws IOException {
        Files.createDirectories(dir.resolve(file).getParent());
        Files.writeString(dir.resolve(file), text, StandardCharsets.UTF_8);
    }

    /** The text with every non-blank line of {@code removed} taken out once, blank lines dropped. */
    private static List<String> withoutLines(String text, String removed) {
        List<String> lines = new ArrayList<>(text.lines().filter(line -> !line.isBlank()).toList());
        removed.lines().filter(line -> !line.isBlank()).forEach(lines::remove);
        return lines;
    }
}
