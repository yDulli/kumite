package gg.kumite.paper.arena;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.ArenaTemplateCodec;
import gg.kumite.paper.config.ArenaSettings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class DefaultArenasTest {

    @Test
    void coversTheTagsOfThePremadeKits() {
        assertThat(DefaultArenas.all()).flatExtracting(arena -> arena.definition().tags())
                .contains("classic", "sumo", "build");
        assertThat(DefaultArenas.all()).extracting(arena -> arena.definition().id())
                .doesNotHaveDuplicates();
    }

    @Test
    void everySpawnStandsOnABlockInsideTheBounds() {
        for (DefaultArenas.Generated arena : DefaultArenas.all()) {
            ArenaDefinition definition = arena.definition();
            ArenaTemplate template = arena.template();
            assertThat(definition.spawns()).as(definition.id()).hasSizeGreaterThanOrEqualTo(2);
            for (ArenaDefinition.Spawn spawn : definition.spawns()) {
                int x = (int) Math.floor(spawn.x());
                int y = (int) Math.floor(spawn.y());
                int z = (int) Math.floor(spawn.z());
                assertThat(definition.bounds().contains(x, y, z)).as(definition.id() + " spawn in bounds").isTrue();
                assertThat(template.blockAt(x, y - 1, z)).as(definition.id() + " floor below spawn")
                        .isNotEqualTo("minecraft:air");
                assertThat(template.contains(x, y, z) ? template.blockAt(x, y, z) : "minecraft:air")
                        .as(definition.id() + " room at spawn").isEqualTo("minecraft:air");
            }
        }
    }

    @Test
    void spawnsFaceEachOther() {
        for (DefaultArenas.Generated arena : DefaultArenas.all()) {
            List<ArenaDefinition.Spawn> spawns = arena.definition().spawns();
            ArenaDefinition.Spawn first = spawns.get(0);
            ArenaDefinition.Spawn second = spawns.get(1);
            // Yaw -90 looks towards +X, yaw 90 towards -X.
            assertThat(first.x()).isLessThan(second.x());
            assertThat(first.yaw()).isEqualTo(-90);
            assertThat(second.yaw()).isEqualTo(90);
        }
    }

    @Test
    void fitIntoTheDefaultSlotAndSurviveSaving() throws Exception {
        for (DefaultArenas.Generated arena : DefaultArenas.all()) {
            ArenaTemplate template = arena.template();
            assertThat(Math.max(template.sizeX(), template.sizeZ())).isLessThanOrEqualTo(256 - 2 * ArenaSettings.CELL_MARGIN);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ArenaTemplateCodec.write(template, bytes);
            assertThat(ArenaTemplateCodec.read(new ByteArrayInputStream(bytes.toByteArray())).hash())
                    .isEqualTo(template.hash());

            List<String> warnings = new ArrayList<>();
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.loadFromString(ArenaYaml.write(arena.definition()));
            assertThat(ArenaYaml.read(yaml, arena.definition().id(), warnings)).isEqualTo(arena.definition());
            assertThat(warnings).isEmpty();
        }
    }

    @Test
    void theSumoRingIsSurroundedByVoid() {
        ArenaTemplate sumo = DefaultArenas.sumo().template();
        assertThat(sumo.blockAt(0, 1, 0)).isEqualTo("minecraft:air");
        assertThat(sumo.blockAt(8, 1, 8)).isEqualTo("minecraft:smooth_sandstone");
        assertThat(List.of(sumo.blockAt(8, 1, 1), sumo.blockAt(1, 1, 8))).containsOnly("minecraft:hay_block[axis=y]");
    }
}
