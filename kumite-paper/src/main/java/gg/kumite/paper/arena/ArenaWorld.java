package gg.kumite.paper.arena;

import gg.kumite.paper.config.ArenaSettings;
import gg.kumite.paper.util.Files2;
import gg.kumite.paper.util.GameRules;
import java.io.IOException;
import java.util.List;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/**
 * The void world {@code kumite_arenas} that holds all arena instances. It is owned by Kumite: deleted and created
 * empty on every start, never saved.
 */
final class ArenaWorld {

    static final String NAME = "kumite_arenas";

    private ArenaWorld() {
    }

    static World create(ArenaSettings settings) throws IOException {
        World existing = Bukkit.getWorld(NAME);
        if (existing != null) {
            Bukkit.unloadWorld(existing, false);
        }
        Files2.deleteRecursively(Bukkit.getWorldContainer().toPath().resolve(NAME));
        World world = new WorldCreator(NAME)
                .environment(World.Environment.NORMAL)
                .generator(new VoidGenerator())
                .biomeProvider(new VoidBiomes())
                .generateStructures(false)
                .createWorld();
        if (world == null) {
            throw new IOException("The server refused to create the world " + NAME);
        }
        world.setAutoSave(false);
        // Every match needs (and at first generates) the chunks around its own instance: arenas are small, short
        // distances let many matches start at once and keep few chunks ticking (M8 load test).
        if (settings.viewDistance() > 0) {
            world.setViewDistance(settings.viewDistance());
        }
        int simulation = settings.simulationDistance() > 0 ? settings.simulationDistance() : world.getSimulationDistance();
        world.setSimulationDistance(Math.min(simulation, world.getViewDistance()));
        world.setDifficulty(Difficulty.NORMAL);
        world.setSpawnLocation(0, settings.baseY() + 64, 0);
        world.setStorm(false);
        world.setThundering(false);
        world.setTime(6000);
        GameRules.set(world, false, "advance_time", "doDaylightCycle");
        GameRules.set(world, false, "advance_weather", "doWeatherCycle");
        GameRules.set(world, false, "spawn_mobs", "doMobSpawning");
        GameRules.set(world, false, "spawn_patrols", "doPatrolSpawning");
        GameRules.set(world, false, "spawn_wandering_traders", "doTraderSpawning");
        GameRules.set(world, false, "spawn_phantoms", "doInsomnia");
        GameRules.set(world, 0, "random_tick_speed", "randomTickSpeed");
        GameRules.set(world, false, "show_advancement_messages", "announceAdvancements");
        // 1.21.6+: the locator bar would point to the players of every other arena, and updating it costs every
        // player's move times the players in the world (the server stalled with 200 players in the M8 load test).
        GameRules.set(world, false, "locator_bar", "locatorBar");
        GameRules.set(world, 0, null, "spawnChunkRadius");
        if (!GameRules.set(world, settings.fireSpread() ? 128 : 0, "fire_spread_radius_around_player", null)) {
            GameRules.set(world, settings.fireSpread(), null, "doFireTick");
        }
        return world;
    }

    /** Unloads the world without saving; its folder is deleted on the next start. */
    static void unload(World world) {
        Bukkit.unloadWorld(world, false);
    }

    /** Generates nothing at all. */
    private static final class VoidGenerator extends ChunkGenerator {

        @Override
        public boolean shouldGenerateNoise() {
            return false;
        }

        @Override
        public boolean shouldGenerateSurface() {
            return false;
        }

        @Override
        public boolean shouldGenerateCaves() {
            return false;
        }

        @Override
        public boolean shouldGenerateDecorations() {
            return false;
        }

        @Override
        public boolean shouldGenerateMobs() {
            return false;
        }

        @Override
        public boolean shouldGenerateStructures() {
            return false;
        }

        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, 0, world.getSpawnLocation().getY(), 0);
        }
    }

    /** The void biome everywhere: no rain, no mobs. */
    private static final class VoidBiomes extends BiomeProvider {

        @Override
        public Biome getBiome(WorldInfo worldInfo, int x, int y, int z) {
            return Biome.THE_VOID;
        }

        @Override
        public List<Biome> getBiomes(WorldInfo worldInfo) {
            return List.of(Biome.THE_VOID);
        }
    }
}
