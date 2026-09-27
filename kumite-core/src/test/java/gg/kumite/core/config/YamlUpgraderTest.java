package gg.kumite.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class YamlUpgraderTest {

    private static final String OLD = """
            # Messages
            chat:
              # The chat line.
              format: "<rank><player> » <message>"
              join: "+ <player>"
            scoreboard:
              lobby: |-
                Online: <online>
                Party: <party>
            hotbar:
              lobby:
                queue: { slot: 0 }
                party: { slot: 4 }
            """;

    private static final String NEW = """
            # Messages
            chat:
              # The chat line.
              format: "<rank><clan><player> » <message>"
              join: "+ <player>"
            scoreboard:
              lobby: |-
                Online: <online>
                Party: <party>
                Clan: <clan>
            hotbar:
              lobby:
                queue: { slot: 0 }
                party: { slot: 4 }
                live: { slot: 6 }
            """;

    private static final Set<String> OPAQUE = Set.of("hotbar.lobby");

    private static Map<String, Set<String>> history(String... versions) {
        Map<String, Set<String>> history = new HashMap<>();
        for (String version : versions) {
            YamlUpgrader.values(version, OPAQUE).forEach((path, value) ->
                    history.computeIfAbsent(path, key -> new HashSet<>()).add(value));
        }
        return history;
    }

    @Test
    void unchangedDefaultsGetTheCurrentValue() {
        YamlUpgrader.Result result = YamlUpgrader.upgrade(OLD, NEW, history(OLD, NEW), OPAQUE);

        assertThat(result.upgradedPaths()).containsExactly("chat.format", "scoreboard.lobby", "hotbar.lobby");
        assertThat(result.yaml()).isEqualTo(NEW);
    }

    @Test
    void valuesTheUserChangedStay() {
        String mine = OLD.replace("\"+ <player>\"", "\"<green>Welcome <player>\"")
                .replace("<rank><player> » <message>", "<player>: <message>")
                .replace("party: { slot: 4 }", "party: { slot: 5 }");

        YamlUpgrader.Result result = YamlUpgrader.upgrade(mine, NEW, history(OLD, NEW), OPAQUE);

        assertThat(result.upgradedPaths()).containsExactly("scoreboard.lobby");
        assertThat(result.yaml()).contains("format: \"<player>: <message>\"")
                .contains("<green>Welcome <player>")
                .contains("party: { slot: 5 }")
                .doesNotContain("live: { slot: 6 }")
                .contains("    Clan: <clan>");
    }

    @Test
    void worksWithOtherIndentationLineEndingsAndNoHistory() {
        String mine = OLD.replace("\n  ", "\n    ").replace("\n", "\r\n");

        YamlUpgrader.Result result = YamlUpgrader.upgrade(mine, NEW, history(OLD), OPAQUE);

        assertThat(result.upgradedPaths()).contains("chat.format");
        assertThat(result.yaml()).contains("    format: \"<rank><clan><player> » <message>\"\r\n")
                .contains("      Clan: <clan>\r\n");
        assertThat(YamlUpgrader.upgrade(mine, NEW, Map.of(), OPAQUE).changed()).isFalse();
        // Nothing to do when the file is already current.
        assertThat(YamlUpgrader.upgrade(NEW, NEW, history(OLD, NEW), OPAQUE).changed()).isFalse();
    }
}
