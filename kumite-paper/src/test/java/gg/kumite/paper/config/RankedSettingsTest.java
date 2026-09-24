package gg.kumite.paper.config;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.util.BundledResources;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class RankedSettingsTest {

    @Test
    void theBundledFileMatchesTheDefaults() throws Exception {
        List<String> warnings = new ArrayList<>();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(new BundledResources(getClass().getClassLoader()).read("ranked.yml"));

        RankedSettings settings = RankedSettings.parse(yaml, warnings);

        assertThat(warnings).isEmpty();
        assertThat(settings.rules()).isEqualTo(RankedSettings.DEFAULT.rules());
        assertThat(settings.belts().belts()).isEqualTo(RankedSettings.DEFAULT_BELTS);
        assertThat(settings.belts().danRanks()).isEqualTo(10);
        assertThat(settings.window()).isEqualTo(RankedSettings.DEFAULT.window());
        assertThat(settings.repeatFactors()).containsExactly(1.0, 0.75, 0.5, 0.25);
        assertThat(settings.rematchCooldown()).isEqualTo(Duration.ofMinutes(2));
        assertThat(settings.softReset()).isEqualTo(RankedSettings.DEFAULT.softReset());
        assertThat(settings.rewards()).isEmpty();
        // Equal files give equal settings, so a reload without changes changes nothing.
        assertThat(RankedSettings.parse(yaml, new ArrayList<>())).isEqualTo(settings);
    }

    @Test
    void brokenValuesFallBackWithWarnings() throws Exception {
        List<String> warnings = new ArrayList<>();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                tau: -1
                placements: 3
                belts:
                  - { name: Rookie, color: "#FFFFFF", min-rating: 0 }
                  - { name: Broken, color: red, min-rating: 1000 }
                  - { name: Master, color: "#000000", min-rating: 1800 }
                repeat-opponents:
                  factors: [1.0, 2, 0.5]
                matchmaking:
                  widen-every: soon
                seasons:
                  rewards:
                    - { belt: Master, commands: ["say {player} is a master of {kit}"] }
                    - { belt: Grandmaster, commands: ["say nope"] }
                    - { top: 3 }
                """);

        RankedSettings settings = RankedSettings.parse(yaml, warnings);

        assertThat(settings.rules().tau()).isEqualTo(0.5);
        assertThat(settings.rules().placements()).isEqualTo(3);
        assertThat(settings.belts().belts()).extracting(belt -> belt.name()).containsExactly("Rookie", "Master");
        assertThat(settings.repeatFactors()).containsExactly(1.0, 0.5);
        assertThat(settings.window().stepMillis()).isEqualTo(5_000);
        assertThat(settings.rewards()).hasSize(1);
        assertThat(settings.rewards().getFirst().belt()).isEqualTo("Master");
        assertThat(warnings).hasSize(6);
    }
}
