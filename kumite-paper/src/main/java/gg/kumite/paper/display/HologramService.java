package gg.kumite.paper.display;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.ranked.LeaderboardService;
import gg.kumite.paper.ranked.RankedDisplay;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.RatingRepository.LeaderboardEntry;
import gg.kumite.paper.storage.Season;
import gg.kumite.paper.util.Files2;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;

/**
 * Leaderboard holograms: one text display per hologram showing the best players of a kit in the active season.
 * The entities are never saved with the world; Kumite spawns them while their chunk is loaded and removes them on
 * shutdown, so no orphaned holograms stay behind. Positions are stored in holograms.yml.
 */
public final class HologramService {

    public static final int MAX_SIZE = 20;
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final NamespacedKey KEY = new NamespacedKey("kumite", "hologram");
    private static final Color BACKGROUND = Color.fromARGB(96, 0, 0, 0);

    /** A hologram as stored in holograms.yml. */
    public record Hologram(String id, String kit, int size, String world, double x, double y, double z) {

        Location location(World world) {
            return new Location(world, x, y, z);
        }
    }

    private final Path file;
    private final Executor io;
    private final LeaderboardService leaderboards;
    private final SeasonService seasons;
    private final KitService kits;
    private final RankedDisplay display;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    private final Map<String, Hologram> holograms = new TreeMap<>();
    private final Map<String, TextDisplay> entities = new HashMap<>();
    private final Map<String, Component> shown = new HashMap<>();
    private TaskHandle ticker;

    public HologramService(Path dataFolder, Executor io, LeaderboardService leaderboards, SeasonService seasons,
                           KitService kits, RankedDisplay display, MessageService messages, PaperScheduler scheduler,
                           KumiteLogger log) {
        this.file = dataFolder.resolve("holograms.yml");
        this.io = io;
        this.leaderboards = leaderboards;
        this.seasons = seasons;
        this.kits = kits;
        this.display = display;
        this.messages = messages;
        this.scheduler = scheduler;
        this.log = log;
    }

    public static boolean isValidId(String id) {
        return ID.matcher(id).matches();
    }

    /** Reads holograms.yml (startup, blocking) and starts updating every two seconds. */
    public void start() {
        apply(read());
        ticker = scheduler.runSyncTimer(this::update, 20, 40);
    }

    /** Re-reads holograms.yml off the main thread; applied on the main thread. */
    public CompletableFuture<Void> reload() {
        return CompletableFuture.supplyAsync(this::read, io).thenAcceptAsync(this::apply, scheduler.syncExecutor());
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
        entities.values().forEach(TextDisplay::remove);
        entities.clear();
        shown.clear();
    }

    public List<Hologram> holograms() {
        return List.copyOf(holograms.values());
    }

    public boolean exists(String id) {
        return holograms.containsKey(id);
    }

    /** Creates a hologram at a location and saves holograms.yml. */
    public CompletableFuture<Void> create(String id, String kit, int size, Location location) {
        holograms.put(id, new Hologram(id, kit, size, location.getWorld().getName(), location.getX(), location.getY(),
                location.getZ()));
        update();
        return save();
    }

    /** Moves a hologram. */
    public CompletableFuture<Void> move(String id, Location location) {
        Hologram current = holograms.get(id);
        holograms.put(id, new Hologram(id, current.kit(), current.size(), location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ()));
        despawn(id);
        update();
        return save();
    }

    public CompletableFuture<Void> delete(String id) {
        holograms.remove(id);
        despawn(id);
        return save();
    }

    private void apply(Map<String, Hologram> loaded) {
        List.copyOf(entities.keySet()).forEach(this::despawn);
        holograms.clear();
        holograms.putAll(loaded);
        update();
    }

    /** Spawns missing holograms in loaded chunks and refreshes their text. */
    private void update() {
        for (Hologram hologram : holograms.values()) {
            World world = Bukkit.getWorld(hologram.world());
            if (world == null) {
                continue;
            }
            Location location = hologram.location(world);
            if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
                continue;
            }
            scheduler.runAtLocation(location, () -> updateOne(hologram, location));
        }
    }

    private void updateOne(Hologram hologram, Location location) {
        if (holograms.get(hologram.id()) != hologram) {
            return;
        }
        Component text = render(hologram);
        TextDisplay entity = entities.get(hologram.id());
        if (entity == null || !entity.isValid()) {
            entity = location.getWorld().spawn(location, TextDisplay.class, display -> {
                display.setPersistent(false);
                display.setBillboard(Display.Billboard.CENTER);
                display.setAlignment(TextDisplay.TextAlignment.CENTER);
                display.setLineWidth(400);
                display.setShadowed(true);
                display.setDefaultBackground(false);
                display.setBackgroundColor(BACKGROUND);
                display.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, hologram.id());
                display.text(text);
            });
            entities.put(hologram.id(), entity);
            shown.put(hologram.id(), text);
        } else if (!text.equals(shown.get(hologram.id()))) {
            entity.text(text);
            shown.put(hologram.id(), text);
        }
    }

    private Component render(Hologram hologram) {
        LoadedKit kit = kits.kit(hologram.kit()).orElse(null);
        Season season = seasons.active().orElse(null);
        String kitName = kit == null ? hologram.kit() : kit.kit().displayName();
        List<Component> lines = new ArrayList<>();
        lines.add(messages.render(Message.HOLOGRAM_TITLE, formatted("kit", kitName),
                placeholder("season", season == null ? "-" : season.name())));
        if (season == null || kit == null) {
            lines.add(messages.render(Message.HOLOGRAM_EMPTY));
            return Component.join(JoinConfiguration.newlines(), lines);
        }
        LeaderboardService.Board board = leaderboards.board(season.id(), kit.id()).orElse(null);
        if (board == null) {
            lines.add(messages.render(Message.HOLOGRAM_LOADING));
        } else if (board.entries().isEmpty()) {
            lines.add(messages.render(Message.HOLOGRAM_EMPTY));
        } else {
            for (LeaderboardEntry entry : board.entries().subList(0, Math.min(hologram.size(), board.entries().size()))) {
                lines.add(messages.render(Message.HOLOGRAM_ENTRY, placeholder("position", entry.position()),
                        placeholder("player", entry.name()),
                        component("standing", display.standing(entry.rating(), OptionalInt.of(entry.position()))),
                        placeholder("wins", entry.rating().wins()),
                        placeholder("losses", entry.rating().losses())));
            }
        }
        return Component.join(JoinConfiguration.newlines(), lines);
    }

    private void despawn(String id) {
        TextDisplay entity = entities.remove(id);
        if (entity != null) {
            entity.remove();
        }
        shown.remove(id);
    }

    private Map<String, Hologram> read() {
        Map<String, Hologram> loaded = new TreeMap<>();
        if (Files.notExists(file)) {
            return loaded;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
        for (String id : yaml.getKeys(false)) {
            ConfigurationSection section = yaml.getConfigurationSection(id);
            if (section == null || !isValidId(id) || section.getString("kit") == null
                    || section.getString("world") == null) {
                log.warn("holograms.yml: '" + id + "' is incomplete, skipped");
                continue;
            }
            loaded.put(id, new Hologram(id, section.getString("kit"),
                    Math.clamp(section.getInt("size", 10), 1, MAX_SIZE), section.getString("world"),
                    section.getDouble("x"), section.getDouble("y"), section.getDouble("z")));
        }
        return loaded;
    }

    private CompletableFuture<Void> save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of("Leaderboard holograms. Manage them in game with /kumite hologram."));
        for (Hologram hologram : holograms.values()) {
            ConfigurationSection section = yaml.createSection(hologram.id());
            section.set("kit", hologram.kit());
            section.set("size", hologram.size());
            section.set("world", hologram.world());
            section.set("x", round(hologram.x()));
            section.set("y", round(hologram.y()));
            section.set("z", round(hologram.z()));
        }
        String content = yaml.saveToString();
        return CompletableFuture.runAsync(() -> {
            try {
                Files2.writeAtomically(file, content.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.error("Could not write holograms.yml: " + e.getMessage());
                throw new CompletionException(e);
            }
        }, io);
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}
