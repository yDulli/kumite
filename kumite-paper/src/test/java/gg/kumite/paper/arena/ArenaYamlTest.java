package gg.kumite.paper.arena;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.core.arena.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ArenaYamlTest {

    @Test
    void writtenFilesReadBackToTheSameArena() throws InvalidConfigurationException {
        ArenaDefinition arena = new ArenaDefinition("dojo", "<primary>The \"Dojo\"", Set.of("classic", "build"),
                List.of(new ArenaDefinition.Spawn(3.5, 1, 4.5, 90, 0), new ArenaDefinition.Spawn(37.5, 1, 28.5, -90, 0)),
                new Box(0, 0, 0, 40, 24, 32), 12,
                new ArenaDefinition.Source("world", new Box(100, 60, -20, 140, 76, 12)),
                "Admin", 1_790_000_000_000L);

        List<String> warnings = new ArrayList<>();
        ArenaDefinition read = ArenaYaml.read(load(ArenaYaml.write(arena)), "dojo", warnings);

        assertThat(read).isEqualTo(arena);
        assertThat(warnings).isEmpty();
    }

    @Test
    void arenasWithoutSourceStillLoad() throws InvalidConfigurationException {
        ArenaDefinition arena = new ArenaDefinition("sumo", "<primary>Sumo", Set.of("sumo"),
                List.of(new ArenaDefinition.Spawn(1, 1, 1, 0, 0), new ArenaDefinition.Spawn(5, 1, 5, 180, 0)),
                new Box(0, 0, 0, 8, 8, 8), 4, null, "unknown", 0);

        ArenaDefinition read = ArenaYaml.read(load(ArenaYaml.write(arena)), "sumo", new ArrayList<>());

        assertThat(read.source()).isNull();
        assertThat(read.spawns()).hasSize(2);
    }

    @Test
    void rejectsArenasWithTooFewSpawnsOrWithoutBounds() {
        assertThatThrownBy(() -> ArenaYaml.read(load("spawns:\n  - [1, 1, 1]\nbounds: { min: [0,0,0], max: [1,1,1] }\n"),
                "x", new ArrayList<>())).hasMessageContaining("at least 2 spawns");
        assertThatThrownBy(() -> ArenaYaml.read(load("spawns:\n  - [1, 1, 1]\n  - [2, 1, 2]\n"),
                "x", new ArrayList<>())).hasMessageContaining("bounds is missing");
    }

    private static YamlConfiguration load(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }
}
