package gg.kumite.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.core.config.YamlMerger.MergeResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class YamlMergerTest {

    private static final String DEFAULTS = """
            # Kumite main configuration
            # Header that must never be duplicated.

            # Internal layout version.
            config-version: 1

            # Language of all texts.
            language: en

            # Colors.
            theme:
              # Primary color.
              primary: "#E5484D"
              # Accent color.
              accent: "#F5C542"

            storage:
              # sqlite, mysql or mariadb.
              type: sqlite
              pool:
                maximum-pool-size: 8
                # Wait this long for a connection.
                connection-timeout: 10s
              properties: {}

            # Free text shown on join.
            motd: |
              Welcome to the dojo.
              # this line is part of the text

              Train hard.
            belts:
              - { name: White, min-rating: 0 }
              - { name: Black, min-rating: 2100 }
            profiles:
              default: { horizontal: 1.0, vertical: 1.0 }
              sumo:
                horizontal: 0.9
                vertical: 0.85
            debug:
              enabled: false
              categories: [all]
            """;

    private static final Set<String> OPAQUE = Set.of("profiles");

    @Test
    void addsMissingTopLevelKeyWithItsComment() {
        String user = """
                config-version: 1
                language: de
                """;
        String defaults = """
                config-version: 1
                language: en

                # Enable debug output.
                debug: false
                """;

        MergeResult result = YamlMerger.merge(user, defaults, Set.of());

        assertThat(result.addedPaths()).containsExactly("debug");
        assertThat(result.yaml()).isEqualTo("""
                config-version: 1
                language: de

                # Enable debug output.
                debug: false
                """);
    }

    @Test
    void insertsNestedKeyAfterItsPreviousSiblingAndKeepsUserValues() {
        String user = """
                storage:
                  type: mysql # we moved to mysql
                  pool:
                    maximum-pool-size: 20
                """;
        String defaults = """
                storage:
                  type: sqlite
                  pool:
                    maximum-pool-size: 8
                    # Wait this long for a connection.
                    connection-timeout: 10s
                  sqlite-file: kumite.db
                """;

        MergeResult result = YamlMerger.merge(user, defaults, Set.of());

        assertThat(result.addedPaths()).containsExactly("storage.pool.connection-timeout", "storage.sqlite-file");
        assertThat(result.yaml()).isEqualTo("""
                storage:
                  type: mysql # we moved to mysql
                  pool:
                    maximum-pool-size: 20
                    # Wait this long for a connection.
                    connection-timeout: 10s
                  sqlite-file: kumite.db
                """);
    }

    @Test
    void insertsBeforeFirstKnownSiblingWhenNoPreviousSiblingExists() {
        String user = """
                # My settings
                language: de
                """;
        String defaults = """
                # File header, separated by a blank line.

                # Internal layout version.
                config-version: 1
                language: en
                """;

        MergeResult result = YamlMerger.merge(user, defaults, Set.of());

        assertThat(result.yaml()).isEqualTo("""
                # Internal layout version.
                config-version: 1
                # My settings
                language: de
                """);
    }

    @Test
    void appendsToEndOfSectionWhenSectionOnlyHasUnknownKeys() {
        String user = """
                theme:
                  custom: "#123456"
                other: true
                """;
        String defaults = """
                theme:
                  primary: "#E5484D"
                other: false
                """;

        MergeResult result = YamlMerger.merge(user, defaults, Set.of());

        assertThat(result.yaml()).isEqualTo("""
                theme:
                  custom: "#123456"
                  primary: "#E5484D"
                other: true
                """);
    }

    @Test
    void reindentsInsertedKeysToTheUsersIndentation() {
        String user = """
                storage:
                    type: sqlite
                """;
        String defaults = """
                storage:
                  type: sqlite
                  pool:
                    size: 8
                """;

        MergeResult result = YamlMerger.merge(user, defaults, Set.of());

        assertThat(result.yaml()).isEqualTo("""
                storage:
                    type: sqlite
                    pool:
                      size: 8
                """);
        assertThat(load(result.yaml())).isEqualTo(load(defaults));
    }

    @Test
    void keepsWindowsLineEndings() {
        String user = "a: 1\r\nb: 2\r\n";
        String defaults = "a: 0\nb: 0\nc: 3\n";

        MergeResult result = YamlMerger.merge(user, defaults, Set.of());

        assertThat(result.yaml()).isEqualTo("a: 1\r\nb: 2\r\nc: 3\r\n");
    }

    @Test
    void addsTrailingNewlineWhenAppendingToFileWithoutOne() {
        MergeResult result = YamlMerger.merge("a: 1", "a: 0\nb: 2\n", Set.of());

        assertThat(result.yaml()).isEqualTo("a: 1\nb: 2\n");
    }

    @Test
    void doesNotReAddEntriesTheUserRemovedFromOpaqueSections() {
        String user = """
                profiles:
                  default: { horizontal: 1.2, vertical: 1.0 }
                """;

        MergeResult result = YamlMerger.merge(user, DEFAULTS, OPAQUE);

        assertThat(result.addedPaths()).doesNotContain("profiles.sumo").contains("config-version", "debug");
        assertThat(load(result.yaml())).extractingByKey("profiles").isEqualTo(load(user).get("profiles"));
    }

    @Test
    void addsOpaqueSectionAsAWholeWhenMissing() {
        MergeResult result = YamlMerger.merge("language: de\n", DEFAULTS, OPAQUE);

        assertThat(load(result.yaml()).get("profiles")).isEqualTo(load(DEFAULTS).get("profiles"));
    }

    @Test
    void keepsUserValueWhenTypeDiffersFromDefault() {
        String user = """
                theme: dark
                """;

        MergeResult result = YamlMerger.merge(user, DEFAULTS, OPAQUE);

        assertThat(load(result.yaml())).containsEntry("theme", "dark");
        assertThat(result.addedPaths()).doesNotContain("theme", "theme.primary");
    }

    @Test
    void treatsFlowCollectionsListsAndBlockScalarsAsAtomicValues() {
        String user = """
                motd: |
                  Custom text
                belts:
                  - { name: Red, min-rating: 0 }
                storage:
                  properties: { useSSL: false }
                """;

        MergeResult result = YamlMerger.merge(user, DEFAULTS, OPAQUE);
        Map<String, Object> merged = load(result.yaml());

        assertThat(merged.get("motd")).isEqualTo("Custom text\n");
        assertThat(merged.get("belts")).isEqualTo(load(user).get("belts"));
        assertThat(section(merged, "storage").get("properties")).isEqualTo(Map.of("useSSL", false));
        assertThat(section(merged, "storage")).containsKeys("type", "pool");
    }

    @Test
    void keepsKeysOnlyTheUserHas() {
        String user = """
                my-own-key: 42
                language: de
                """;

        MergeResult result = YamlMerger.merge(user, DEFAULTS, OPAQUE);

        assertThat(load(result.yaml())).containsEntry("my-own-key", 42).containsEntry("language", "de");
    }

    @Test
    void neverDuplicatesTheFileHeader() {
        MergeResult result = YamlMerger.merge("language: de\n", DEFAULTS, OPAQUE);

        assertThat(result.yaml()).doesNotContain("Header that must never be duplicated");
    }

    @Test
    void emptyFileReceivesTheCompleteDefault() {
        MergeResult result = YamlMerger.merge("# just a comment\n\n", DEFAULTS, OPAQUE);

        assertThat(result.yaml()).isEqualTo(DEFAULTS);
        assertThat(result.addedPaths()).contains("config-version", "debug");
    }

    @Test
    void mergingTwiceAddsNothing() {
        MergeResult first = YamlMerger.merge("language: de\n", DEFAULTS, OPAQUE);
        MergeResult second = YamlMerger.merge(first.yaml(), DEFAULTS, OPAQUE);

        assertThat(second.changed()).isFalse();
        assertThat(second.yaml()).isEqualTo(first.yaml());
    }

    @Test
    void unchangedFileIsReturnedAsIs() {
        MergeResult result = YamlMerger.merge(DEFAULTS, DEFAULTS, OPAQUE);

        assertThat(result.changed()).isFalse();
        assertThat(result.yaml()).isSameAs(DEFAULTS);
    }

    @Test
    void reportsWarningInsteadOfBreakingFilesItDoesNotUnderstand() {
        String user = """
                - just
                - a list
                """;

        MergeResult result = YamlMerger.merge(user, DEFAULTS, OPAQUE);

        assertThat(result.changed()).isFalse();
        assertThat(result.yaml()).isEqualTo(user);
        assertThat(result.warnings()).hasSize(1);
    }

    @Test
    void rejectsInvalidDefaults() {
        assertThatThrownBy(() -> YamlMerger.merge("a: 1\n", "- not a mapping\n", Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * Removes every single key of the default file (one at a time, with its comments) and checks that the merge
     * restores a document that is semantically identical to the defaults.
     */
    @Test
    void restoresEveryRemovedKeyExactly() {
        YamlOutline outline = YamlOutline.parse(DEFAULTS);
        List<YamlOutline.Node> nodes = new ArrayList<>();
        collect(outline.roots(), nodes);
        Map<String, Object> expected = load(DEFAULTS);

        assertThat(nodes).hasSizeGreaterThan(15);
        for (YamlOutline.Node node : nodes) {
            if (isInsideOpaque(node.path())) {
                continue;
            }
            List<String> lines = new ArrayList<>(outline.lines());
            lines.subList(node.triviaStart(), node.lastLine() + 1).clear();
            String user = String.join("\n", lines) + "\n";

            MergeResult result = YamlMerger.merge(user, DEFAULTS, OPAQUE);

            assertThat(result.addedPaths()).as("added paths when removing %s", node.path()).containsExactly(node.path());
            assertThat(load(result.yaml())).as("merged document when removing %s", node.path()).isEqualTo(expected);
        }
    }

    private static boolean isInsideOpaque(String path) {
        return OPAQUE.stream().anyMatch(opaque -> path.startsWith(opaque + "."));
    }

    private static void collect(List<YamlOutline.Node> nodes, List<YamlOutline.Node> out) {
        for (YamlOutline.Node node : nodes) {
            out.add(node);
            if (node.children() != null) {
                collect(node.children(), out);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> map, String key) {
        return (Map<String, Object>) map.get(key);
    }

    private static Map<String, Object> load(String yaml) {
        return new Yaml().load(yaml);
    }
}
