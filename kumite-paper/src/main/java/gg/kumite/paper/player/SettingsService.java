package gg.kumite.paper.player;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.player.PlayerSettings;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.SettingsRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Players' personal settings: loaded when they join, kept in memory while online, written through to the database.
 * Until a player's settings are loaded (or if they never changed any) the defaults from config.yml apply.
 */
public final class SettingsService {

    private final SettingsRepository repository;
    private final Supplier<PlayerSettings> defaults;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    // Concurrent: placeholders and the scoreboard may read from other threads.
    private final Map<UUID, PlayerSettings> cache = new ConcurrentHashMap<>();
    private final List<BiConsumer<Player, PlayerSettings>> listeners = new ArrayList<>();

    public SettingsService(SettingsRepository repository, Supplier<PlayerSettings> defaults, PaperScheduler scheduler,
                           KumiteLogger log) {
        this.repository = repository;
        this.defaults = defaults;
        this.scheduler = scheduler;
        this.log = log;
    }

    /** Runs on the main thread whenever a player's settings are loaded or changed. */
    public void onChange(BiConsumer<Player, PlayerSettings> listener) {
        listeners.add(listener);
    }

    public void load(UUID player) {
        repository.load(player, defaults.get()).whenCompleteAsync((settings, error) -> {
            if (error != null) {
                log.warn("Could not load the settings of " + player + ": " + error.getMessage());
                return;
            }
            Player online = Bukkit.getPlayer(player);
            if (online != null) {
                cache.put(player, settings);
                listeners.forEach(listener -> listener.accept(online, settings));
            }
        }, scheduler.syncExecutor());
    }

    public void unload(UUID player) {
        cache.remove(player);
    }

    public PlayerSettings get(UUID player) {
        return cache.getOrDefault(player, defaults.get());
    }

    /** Changes a player's settings and stores them in the background. */
    public void set(Player player, PlayerSettings settings) {
        cache.put(player.getUniqueId(), settings);
        listeners.forEach(listener -> listener.accept(player, settings));
        repository.save(player.getUniqueId(), player.getName(), settings).exceptionally(error -> {
            log.warn("Could not save the settings of " + player.getName() + ": " + error.getMessage());
            return null;
        });
    }
}
