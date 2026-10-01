package gg.kumite.paper.lobby;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.config.HotbarSettings;
import gg.kumite.paper.config.LobbySettings;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.util.Files2;
import gg.kumite.paper.util.GameRules;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * The lobby ("Dojo"): its position (stored in {@code lobby.yml}) and the clean state players get there. Kumite
 * assumes a dedicated practice server, so the lobby state replaces whatever the player had before.
 */
public final class LobbyService {

    /** Position as stored; the world may not be loaded. */
    private record StoredLocation(String world, double x, double y, double z, float yaw, float pitch) {
    }

    private final Path file;
    private final Executor io;
    private final Supplier<LobbySettings> settings;
    private final PlayerStateService states;
    private final HotbarService hotbar;
    private final PartyService parties;
    private final Supplier<World> arenaWorld;
    private final KumiteLogger log;
    private StoredLocation stored;

    /**
     * @param arenaWorld the arena world (players there are never in the lobby)
     */
    public LobbyService(Path dataFolder, Executor io, Supplier<LobbySettings> settings, PlayerStateService states,
                        PartyService parties, HotbarService hotbar, Supplier<World> arenaWorld, KumiteLogger log) {
        this.parties = parties;
        this.file = dataFolder.resolve("lobby.yml");
        this.io = io;
        this.settings = settings;
        this.states = states;
        this.hotbar = hotbar;
        this.arenaWorld = arenaWorld;
        this.log = log;
    }

    /** Whether the player is in the lobby: idle, queued or waiting in an event, and not in the arena world. */
    public boolean isInLobby(Player player) {
        if (player.getWorld() == arenaWorld.get()) {
            return false;
        }
        return states.activity(player).map(activity -> activity == Activity.QUEUE || activity == Activity.EVENT)
                .orElse(true);
    }

    public LobbySettings settings() {
        return settings.get();
    }

    /** Reads lobby.yml. Startup only (blocking). */
    public void loadBlocking() {
        stored = read();
        applyWorldRules();
    }

    /** Re-reads lobby.yml off the main thread; the result is applied on the calling future's thread. */
    public CompletableFuture<Void> reload(Executor sync) {
        return CompletableFuture.supplyAsync(this::read, io).thenAcceptAsync(location -> {
            stored = location;
            applyWorldRules();
        }, sync);
    }

    private StoredLocation read() {
        if (Files.notExists(file)) {
            return null;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
        String world = yaml.getString("world");
        if (world == null || world.isBlank()) {
            log.warn("lobby.yml has no world, using the spawn of the main world");
            return null;
        }
        return new StoredLocation(world, yaml.getDouble("x"), yaml.getDouble("y"), yaml.getDouble("z"),
                (float) yaml.getDouble("yaw"), (float) yaml.getDouble("pitch"));
    }

    /**
     * The lobby world's rules from config.yml: always noon, clear weather, no mobs, no locator bar. Changes the world's
     * game rules, so only switched options are touched.
     */
    public void applyWorldRules() {
        World world = location().getWorld();
        LobbySettings current = settings.get();
        if (current.alwaysDay()) {
            GameRules.set(world, false, "advance_time", "doDaylightCycle");
            world.setTime(6000);
        }
        if (current.clearWeather()) {
            GameRules.set(world, false, "advance_weather", "doWeatherCycle");
            world.setStorm(false);
            world.setThundering(false);
        }
        if (current.noMobs()) {
            GameRules.set(world, false, "spawn_mobs", "doMobSpawning");
        }
        if (current.noLocatorBar()) {
            // 1.21.6+: every player is a waypoint for everyone in the world – costly with many players (M8 load test).
            GameRules.set(world, false, "locator_bar", "locatorBar");
        }
    }

    /** Whether a lobby position was set with /kumite setlobby. */
    public boolean isSet() {
        return stored != null;
    }

    /** The lobby position; the main world's spawn if none is set or its world is not loaded. */
    public Location location() {
        StoredLocation current = stored;
        if (current != null) {
            World world = Bukkit.getWorld(current.world());
            if (world != null) {
                return new Location(world, current.x(), current.y(), current.z(), current.yaw(), current.pitch());
            }
        }
        return Bukkit.getWorlds().getFirst().getSpawnLocation().add(0.5, 0, 0.5);
    }

    /** Sets the lobby position and writes lobby.yml in the background. */
    public CompletableFuture<Void> set(Location location) {
        StoredLocation updated = new StoredLocation(location.getWorld().getName(), location.getX(), location.getY(),
                location.getZ(), location.getYaw(), location.getPitch());
        stored = updated;
        applyWorldRules();
        String yaml = String.format(Locale.ROOT, """
                # The lobby position. Set it in game with /kumite setlobby.
                world: "%s"
                x: %.3f
                y: %.3f
                z: %.3f
                yaw: %.1f
                pitch: %.1f
                """, updated.world(), updated.x(), updated.y(), updated.z(), updated.yaw(), updated.pitch());
        return CompletableFuture.runAsync(() -> {
            try {
                Files2.writeAtomically(file, yaml.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.error("Could not write lobby.yml: " + e.getMessage());
                throw new CompletionException(e);
            }
        }, io);
    }

    /** Resets the player, gives them the lobby hotbar and teleports them to the lobby. */
    public void send(Player player) {
        reset(player);
        hotbar.give(player, lobbyHotbar(player));
        player.teleportAsync(location());
    }

    /** The hotbar of a player in the lobby: the party hotbar in a party, else the lobby hotbar. */
    private HotbarSettings.State lobbyHotbar(Player player) {
        return parties.party(player)
                .map(party -> party.isLeader(player.getUniqueId()) ? HotbarSettings.State.PARTY_LEADER
                        : HotbarSettings.State.PARTY_MEMBER)
                .orElse(HotbarSettings.State.LOBBY);
    }

    /**
     * Gives the hotbar of the player's current state: the queue items while queued, the lobby (or party) items when
     * they are in the lobby without an activity. Other activities (matches, the kit editor) manage their own inventory.
     */
    public void refreshHotbar(Player player) {
        Optional<Activity> activity = states.activity(player);
        if (activity.isPresent() && activity.get() == Activity.QUEUE) {
            hotbar.give(player, HotbarSettings.State.QUEUE);
        } else if (activity.isPresent() && activity.get() == Activity.EVENT) {
            hotbar.give(player, HotbarSettings.State.EVENT);
        } else if (activity.isEmpty() && isInLobby(player)) {
            hotbar.give(player, lobbyHotbar(player));
        }
    }

    /** Like {@link #send} but teleports immediately (for players who are quitting or a stopping server). */
    public void sendNow(Player player) {
        reset(player);
        hotbar.give(player, lobbyHotbar(player));
        player.teleport(location());
    }

    /** Brings a player back to the lobby position without changing anything else (e.g. after falling). */
    public void rescue(Player player) {
        player.setFallDistance(0);
        player.setVelocity(new Vector());
        player.teleportAsync(location());
    }

    /** The lobby state: empty inventory, full health and food, no effects, lobby game mode. */
    public void reset(Player player) {
        player.closeInventory();
        player.getInventory().clear();
        player.setItemOnCursor(null);
        player.clearActivePotionEffects();
        GameMode gameMode = settings.get().gameMode();
        player.setGameMode(gameMode);
        player.setAllowFlight(gameMode == GameMode.CREATIVE || gameMode == GameMode.SPECTATOR);
        player.setFlying(gameMode == GameMode.SPECTATOR);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        player.setHealth(maxHealth == null ? 20.0 : maxHealth.getValue());
        player.setFoodLevel(20);
        player.setSaturation(5f);
        player.setExhaustion(0f);
        player.setFireTicks(0);
        player.setFreezeTicks(0);
        player.setFallDistance(0);
        player.setArrowsInBody(0, false);
        player.setLevel(0);
        player.setExp(0);
        player.setVelocity(new Vector());
    }
}
