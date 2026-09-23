package gg.kumite.paper.player;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.kit.KitLayoutService;
import gg.kumite.paper.storage.PlayerRepository;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Player lifecycle: records joins, loads and drops per-player data, ends activities on quit.
 */
public final class PlayerListener implements Listener {

    private final PlayerRepository players;
    private final KitLayoutService layouts;
    private final PlayerStateService states;
    private final KumiteLogger log;

    public PlayerListener(PlayerRepository players, KitLayoutService layouts, PlayerStateService states,
                          KumiteLogger log) {
        this.players = players;
        this.layouts = layouts;
        this.states = states;
        this.log = log;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        players.recordJoin(player.getUniqueId(), player.getName(), System.currentTimeMillis())
                .exceptionally(error -> {
                    log.warn("Could not record the join of " + player.getName() + ": " + error.getMessage());
                    return null;
                });
        layouts.load(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        states.handleQuit(event.getPlayer());
        layouts.unload(event.getPlayer().getUniqueId());
    }
}
