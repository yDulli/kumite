package gg.kumite.paper.kit;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KitRule;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class KitYamlTest {

    @Test
    void writtenFilesReadBackToTheSameKit() throws InvalidConfigurationException {
        Kit kit = Kit.create("nodebuff", "splash_potion")
                .withDisplayName("<#E5484D>No\"Debuff\\")
                .withRanked(true);
        kit = KitRule.ARENA_TAGS.apply(kit, "classic,build");
        kit = KitRule.PEARL_COOLDOWN.apply(kit, "1m30s");
        kit = KitRule.KNOCKBACK.apply(kit, "sumo");
        kit = KitRule.WIN_CONDITION.apply(kit, "fall");
        kit = KitRule.BUILD.apply(kit, "true");

        List<String> warnings = new ArrayList<>();
        Kit read = KitYaml.read(load(KitYaml.write(kit)), "nodebuff", warnings);

        assertThat(read).isEqualTo(kit);
        assertThat(warnings).isEmpty();
    }

    @Test
    void theSpecExampleFormatIsReadable() throws InvalidConfigurationException {
        String spec = """
                id: nodebuff
                display-name: "<#E5484D>NoDebuff"
                icon: SPLASH_POTION
                ranked: true
                arena-tags: [classic]
                win-condition: death          # death | fall (Sumo)
                rules:
                  build: false
                  hunger: true
                  natural-regen: true
                  fall-damage: true
                  legacy-combat: true         # kein Angriffs-Cooldown, kein Sweep
                  pearl-cooldown: 15s
                  max-duration: 10m
                  knockback: default          # Profil aus knockback.yml
                """;
        List<String> warnings = new ArrayList<>();

        Kit kit = KitYaml.read(load(spec), "nodebuff", warnings);

        assertThat(warnings).isEmpty();
        assertThat(kit.icon()).isEqualTo("splash_potion");
        assertThat(kit.ranked()).isTrue();
        assertThat(kit.rules().legacyCombat()).isTrue();
        assertThat(kit.rules().pearlCooldown()).hasSeconds(15);
    }

    @Test
    void invalidValuesFallBackWithWarnings() throws InvalidConfigurationException {
        String broken = """
                id: other
                win-condition: points
                arena-tags: ["Bad Tag"]
                rules:
                  pearl-cooldown: soon
                  max-duration: 0s
                """;
        List<String> warnings = new ArrayList<>();

        Kit kit = KitYaml.read(load(broken), "sumo", warnings);

        assertThat(kit.id()).isEqualTo("sumo");
        assertThat(kit.arenaTags()).containsExactly("classic");
        assertThat(warnings).hasSize(5);
    }

    private static YamlConfiguration load(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }
}
