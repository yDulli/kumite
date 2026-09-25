package gg.kumite.paper.player;

import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.config.LobbySettings;
import gg.kumite.paper.display.ScoreboardService;
import gg.kumite.paper.kit.KitLayoutService;
import gg.kumite.paper.lobby.LobbyService;
import gg.kumite.paper.lobby.VisibilityService;
import gg.kumite.paper.ranked.RatingService;
import gg.kumite.paper.storage.PlayerRepository;
import java.util.function.Supplier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Player lifecycle: records joins, loads and drops per-player data (kit layouts, ratings, stats, settings), sends
 * joining players to the lobby, sets up their scoreboard and ends activities on quit.
 */
public final class PlayerListener implements Listener {

    private final PlayerRepository players;
    private final KitLayoutService layouts;
    private final RatingService ratings;
    private final SettingsService settings;
    private final PlayerStateService states;
    private final LobbyService lobby;
    private final Supplier<LobbySettings> lobbySettings;
    private final ScoreboardService scoreboards;
    private final VisibilityService visibility;
    private final KumiteLogger log;

    public PlayerListener(PlayerRepository players, KitLayoutService layouts, RatingService ratings,
                          SettingsService settings, PlayerStateService states, LobbyService lobby,
                          Supplier<LobbySettings> lobbySettings, ScoreboardService scoreboards,
                          VisibilityService visibility, KumiteLogger log) {
        this.players = players;
        this.layouts = layouts;
        this.ratings = ratings;
        this.settings = settings;
        this.states = states;
        this.lobby = lobby;
        this.lobbySettings = lobbySettings;
        this.scoreboards = scoreboards;
        this.visibility = visibility;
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
        ratings.load(player.getUniqueId());
        settings.load(player.getUniqueId());
        if (lobbySettings.get().teleportOnJoin()) {
            lobby.send(player);
        } else {
            lobby.refreshHotbar(player);
        }
        scoreboards.join(player);
        visibility.refresh(player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        states.handleQuit(player);
        layouts.unload(player.getUniqueId());
        ratings.unload(player.getUniqueId());
        settings.unload(player.getUniqueId());
        scoreboards.quit(player);
        visibility.forget(player);
    }
}
