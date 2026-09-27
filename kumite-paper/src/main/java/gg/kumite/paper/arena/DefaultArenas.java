package gg.kumite.paper.arena;

import gg.kumite.core.arena.ArenaTemplate;
import gg.kumite.core.arena.Box;
import java.util.List;
import java.util.Set;

/**
 * Arenas Kumite ships with, generated in code so a fresh server can start matches for every default kit:
 * a dojo for classic kits, a sumo ring and a build field. They are saved to {@code arenas/} on the first start (and
 * by {@code /kumite arena defaults}); owners can replace them with their own builds at any time.
 */
public final class DefaultArenas {

    /** A generated arena: settings plus blocks. */
    public record Generated(ArenaDefinition definition, ArenaTemplate template) {
    }

    private DefaultArenas() {
    }

    public static List<Generated> all() {
        return List.of(dojo(), sumo(), field(), spleef());
    }

    /**
     * 41 × 41 dojo: stone floor with a birch "tatami" mat framed in red, walls of dark oak posts with white
     * paper panels (shoji) and a dark beam on top, lanterns in the corners.
     */
    static Generated dojo() {
        int size = 41;
        ArenaTemplate.Builder blocks = ArenaTemplate.builder(size, 6, size);
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                boolean mat = x >= 6 && x <= 34 && z >= 6 && z <= 34;
                boolean matBorder = mat && (x == 6 || x == 34 || z == 6 || z == 34);
                blocks.set(x, 0, z, matBorder ? "minecraft:red_terracotta" : mat ? "minecraft:birch_planks"
                        : "minecraft:polished_andesite");
                boolean wall = x == 0 || z == 0 || x == size - 1 || z == size - 1;
                if (wall) {
                    // A post every five blocks along each wall.
                    boolean post = z == 0 || z == size - 1 ? x % 5 == 0 : z % 5 == 0;
                    for (int y = 1; y <= 3; y++) {
                        blocks.set(x, y, z, post ? "minecraft:stripped_dark_oak_log[axis=y]" : "minecraft:white_concrete");
                    }
                    blocks.set(x, 4, z, "minecraft:dark_oak_planks");
                }
            }
        }
        for (int[] corner : new int[][] {{2, 2}, {38, 2}, {2, 38}, {38, 38}}) {
            blocks.set(corner[0], 1, corner[1], "minecraft:lantern[hanging=false,waterlogged=false]");
        }
        ArenaDefinition definition = new ArenaDefinition("dojo", "<primary>Dojo", Set.of("classic"),
                List.of(new ArenaDefinition.Spawn(10.5, 1, 20.5, -90, 0), new ArenaDefinition.Spawn(30.5, 1, 20.5, 90, 0)),
                new Box(0, 0, 0, size - 1, 12, size - 1), 5, null, "Kumite", 0);
        return new Generated(definition, blocks.build());
    }

    /**
     * Sumo ring (dohyo) floating in the void: sandstone surface inside a ring of straw bales, two white start lines.
     * Falling off the platform loses the round.
     */
    static Generated sumo() {
        int size = 17;
        int center = 8;
        ArenaTemplate.Builder blocks = ArenaTemplate.builder(size, 2, size);
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                double distance = Math.sqrt((x - center) * (x - center) + (z - center) * (z - center));
                if (distance > 7.5) {
                    continue;
                }
                blocks.set(x, 0, z, "minecraft:spruce_planks");
                String surface;
                if (distance > 6.5) {
                    surface = "minecraft:hay_block[axis=y]";
                } else if ((x == center - 2 || x == center + 2) && Math.abs(z - center) <= 1) {
                    surface = "minecraft:white_concrete";
                } else {
                    surface = "minecraft:smooth_sandstone";
                }
                blocks.set(x, 1, z, surface);
            }
        }
        // The bounds reach well past the ring and below it, so players knocked off fall freely until they lose.
        ArenaDefinition definition = new ArenaDefinition("sumo", "<primary>Sumo Ring", Set.of("sumo"),
                List.of(new ArenaDefinition.Spawn(center - 2.5, 2, center + 0.5, -90, 0),
                        new ArenaDefinition.Spawn(center + 3.5, 2, center + 0.5, 90, 0)),
                new Box(-6, -8, -6, size + 5, 10, size + 5), 2, null, "Kumite", 0);
        return new Generated(definition, blocks.build());
    }

    /**
     * Spleef: a round floor of snow floating in the void, one block thick. Whoever falls through loses the round.
     */
    static Generated spleef() {
        int size = 25;
        int center = 12;
        ArenaTemplate.Builder blocks = ArenaTemplate.builder(size, 1, size);
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                double distance = Math.sqrt((x - center) * (x - center) + (z - center) * (z - center));
                if (distance <= 11.5) {
                    blocks.set(x, 0, z, distance > 10.5 ? "minecraft:packed_ice" : "minecraft:snow_block");
                }
            }
        }
        ArenaDefinition definition = new ArenaDefinition("spleef", "<primary>Spleef Floor", Set.of("spleef"),
                List.of(new ArenaDefinition.Spawn(center - 5.5, 1, center + 0.5, -90, 0),
                        new ArenaDefinition.Spawn(center + 6.5, 1, center + 0.5, 90, 0)),
                new Box(-6, -10, -6, size + 5, 10, size + 5), 1, null, "Kumite", 0);
        return new Generated(definition, blocks.build());
    }

    /** 51 × 51 grass field on dirt and stone with a stone brick border, room to build 20 blocks high. */
    static Generated field() {
        int size = 51;
        ArenaTemplate.Builder blocks = ArenaTemplate.builder(size, 4, size);
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                blocks.set(x, 0, z, "minecraft:stone");
                blocks.set(x, 1, z, "minecraft:dirt");
                blocks.set(x, 2, z, "minecraft:grass_block[snowy=false]");
                if (x == 0 || z == 0 || x == size - 1 || z == size - 1) {
                    blocks.set(x, 3, z, "minecraft:stone_bricks");
                }
            }
        }
        ArenaDefinition definition = new ArenaDefinition("field", "<primary>Build Field", Set.of("build"),
                List.of(new ArenaDefinition.Spawn(12.5, 3, 25.5, -90, 0), new ArenaDefinition.Spawn(38.5, 3, 25.5, 90, 0)),
                new Box(1, 0, 1, size - 2, 30, size - 2), 23, null, "Kumite", 0);
        return new Generated(definition, blocks.build());
    }
}
