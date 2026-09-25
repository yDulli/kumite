package gg.kumite.paper.lobby;

import gg.kumite.paper.player.SettingsService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.plugin.Plugin;

/**
 * Hides the other players in the lobby from players who switched off "show players" in /settings. Only undoes
 * what it hid itself, so it never reveals a spectator that a match hides from its fighters.
 */
public final class VisibilityService implements Listener {

    private final Plugin plugin;
    private final LobbyService lobby;
    private final SettingsService settings;
    private final Map<UUID, Set<UUID>> hidden = new HashMap<>();

    public VisibilityService(Plugin plugin, LobbyService lobby, SettingsService settings) {
        this.plugin = plugin;
        this.lobby = lobby;
        this.settings = settings;
    }

    /** Re-evaluates who the player sees and who sees the player. */
    public void refresh(Player player) {
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(player)) {
                update(player, other);
                update(other, player);
            }
        }
    }

    private void update(Player viewer, Player target) {
        boolean hide = lobby.isInLobby(viewer) && lobby.isInLobby(target)
                && !settings.get(viewer.getUniqueId()).showPlayers();
        Set<UUID> hiddenByViewer = hidden.computeIfAbsent(viewer.getUniqueId(), ignored -> new HashSet<>());
        if (hide && hiddenByViewer.add(target.getUniqueId())) {
            viewer.hidePlayer(plugin, target);
        } else if (!hide && hiddenByViewer.remove(target.getUniqueId())) {
            viewer.showPlayer(plugin, target);
        }
    }

    /** Entering or leaving the lobby world changes who is in the lobby. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        refresh(event.getPlayer());
    }

    /** Forgets a player who quits. */
    public void forget(Player player) {
        hidden.remove(player.getUniqueId());
        for (Set<UUID> targets : hidden.values()) {
            targets.remove(player.getUniqueId());
        }
    }
}
