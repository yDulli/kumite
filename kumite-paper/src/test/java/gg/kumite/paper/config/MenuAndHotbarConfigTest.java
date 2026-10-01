package gg.kumite.paper.config;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSettings;
import gg.kumite.paper.menu.MenuSounds;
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
            "trims", "settings", "stats", "leaderboard-kits", "leaderboard", "2v2", "party", "party-none", "party-invite",
            "party-fight", "party-kits", "party-duel", "bot", "bot-kits", "live", "clan", "clan-none",
            "clan-top");

    private final BundledResources resources = new BundledResources(getClass().getClassLoader());

    @Test
    void theBundledMenusAreValidAndComplete() throws Exception {
        List<String> warnings = new ArrayList<>();

        MenuSettings settings = MenuConfig.parse(yaml("menus.yml"), warnings);
        Map<String, MenuLayout> menus = settings.layouts();

        assertThat(warnings).isEmpty();
        assertThat(menus).containsOnlyKeys(MENUS);
        assertThat(menus.get("editor").filler()).isEqualTo(Material.GRAY_STAINED_GLASS_PANE);
        // Every bundled menu is a big chest.
        assertThat(menus.values()).allSatisfy(layout -> assertThat(layout.rows()).isEqualTo(6));
        assertThat(menus.get("queue").center()).isTrue();
        assertThat(menus.get("queue").content("kits", 7, 54)).containsExactly(19, 20, 21, 22, 23, 24, 25);
        assertThat(menus.get("queue").border()).isEqualTo(Material.BLACK_STAINED_GLASS_PANE);
        assertThat(settings.sounds()).isEqualTo(MenuSounds.DEFAULT);
        assertThat(menus.get("stats").content("kits", 20, 54)).hasSize(14).startsWith(10, 11).endsWith(25);
        assertThat(menus.get("leaderboard").slot("self", -1)).isEqualTo(49);
    }

    @Test
    void framedMenusGetARowBelowTheirContent() {
        MenuLayout framed = new MenuLayout(0, Material.BLACK_STAINED_GLASS_PANE, null,
                Map.of("info", List.of(4), "kits", MenuConfig.slots(List.of("10-16", "19-25"))));

        assertThat(framed.rows(3, "kits")).isEqualTo(3);
        assertThat(framed.rows(9, "kits")).isEqualTo(4);
        assertThat(MenuLayout.isFrame(0, 27)).isTrue();
        assertThat(MenuLayout.isFrame(17, 27)).isTrue();
        assertThat(MenuLayout.isFrame(13, 27)).isFalse();
        assertThat(MenuLayout.isFrame(22, 27)).isTrue();
    }

    @Test
    void brokenSoundsKeepTheirDefault() throws Exception {
        List<String> warnings = new ArrayList<>();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                sounds:
                  click: "not a sound"
                  error: ""
                """);

        MenuSounds sounds = MenuConfig.parse(yaml, warnings).sounds();

        assertThat(warnings).hasSize(1);
        assertThat(sounds.click()).isEqualTo(MenuSounds.DEFAULT.click());
        assertThat(sounds.error()).isNull();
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

        MenuLayout queue = MenuConfig.parse(yaml, warnings).layouts().get("queue");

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
                .containsExactly("queue", "ranked", "bot", "party", "spectate", "kiteditor", "stats");
        assertThat(hotbar.items(HotbarSettings.State.PARTY_LEADER)).extracting(HotbarSettings.Item::command)
                .containsExactly("party fight", "party", "kiteditor", "party leave");
        assertThat(hotbar.items(HotbarSettings.State.PARTY_MEMBER)).extracting(HotbarSettings.Item::command)
                .containsExactly("party", "kiteditor", "party leave");
        assertThat(hotbar.items(HotbarSettings.State.QUEUE)).extracting(HotbarSettings.Item::command)
                .containsExactly("leave");
        assertThat(hotbar.items(HotbarSettings.State.EVENT)).extracting(HotbarSettings.Item::command)
                .containsExactly("event leave");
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
