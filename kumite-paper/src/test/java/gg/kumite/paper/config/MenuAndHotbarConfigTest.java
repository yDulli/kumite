package gg.kumite.paper.config;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.util.BundledResources;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class MenuAndHotbarConfigTest {

    /** Every menu the code opens (see the {@code menus.get("…")} calls). */
    private static final List<String> MENUS = List.of("queue", "ranked", "duel", "kit-editor", "editor", "kit-room",
            "trims", "settings", "stats", "leaderboard-kits", "leaderboard");

    private final BundledResources resources = new BundledResources(getClass().getClassLoader());

    @Test
    void theBundledMenusAreValidAndComplete() throws Exception {
        List<String> warnings = new ArrayList<>();

        Map<String, MenuLayout> menus = MenuConfig.parse(yaml("menus.yml"), warnings);

        assertThat(warnings).isEmpty();
        assertThat(menus).containsOnlyKeys(MENUS);
        assertThat(menus.get("settings").filler()).isEqualTo(Material.GRAY_STAINED_GLASS_PANE);
        assertThat(menus.get("stats").content("kits", 20, 54)).hasSize(14).startsWith(10, 11).endsWith(25);
        assertThat(menus.get("leaderboard").slot("self", -1)).isEqualTo(49);
    }

    @Test
    void slotsAcceptNumbersRangesAndLists() {
        assertThat(MenuConfig.slots(4)).containsExactly(4);
        assertThat(MenuConfig.slots("10-12")).containsExactly(10, 11, 12);
        assertThat(MenuConfig.slots(List.of("0-1", 8))).containsExactly(0, 1, 8);
        assertThat(MenuConfig.slots(-1)).containsExactly(-1);
    }

    @Test
    void brokenMenuEntriesAreSkippedWithWarnings() throws Exception {
        List<String> warnings = new ArrayList<>();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                queue:
                  rows: 9
                  filler: not_a_material
                  slots:
                    kits: ["16-10"]
                    back: 60
                """);

        MenuLayout queue = MenuConfig.parse(yaml, warnings).get("queue");

        assertThat(warnings).hasSize(4);
        assertThat(queue.rows()).isZero();
        assertThat(queue.filler()).isNull();
        assertThat(queue.slots()).isEmpty();
    }

    @Test
    void theBundledHotbarIsValidAndEveryItemHasATextInEveryLanguage() throws Exception {
        List<String> warnings = new ArrayList<>();

        HotbarSettings hotbar = HotbarSettings.parse(yaml("hotbar.yml"), warnings);

        assertThat(warnings).isEmpty();
        assertThat(hotbar.items(HotbarSettings.State.LOBBY)).extracting(HotbarSettings.Item::command)
                .containsExactly("queue", "ranked", "kiteditor", "stats", "leaderboard", "settings");
        assertThat(hotbar.items(HotbarSettings.State.QUEUE)).extracting(HotbarSettings.Item::command)
                .containsExactly("leave");
        for (String language : ConfigService.BUNDLED_LANGUAGES) {
            YamlConfiguration messages = yaml("messages/" + language + ".yml");
            for (HotbarSettings.State state : HotbarSettings.State.values()) {
                for (HotbarSettings.Item item : hotbar.items(state)) {
                    assertThat(messages.getString("hotbar." + state.id() + "." + item.id()))
                            .as(language + ": hotbar." + state.id() + "." + item.id()).isNotBlank();
                }
            }
        }
    }

    private YamlConfiguration yaml(String path) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(resources.read(path));
        return yaml;
    }
}
