package gg.kumite.paper.config;

import org.bukkit.GameMode;

/**
 * The {@code lobby} section of config.yml.
 *
 * @param gameMode       game mode of players in the lobby
 * @param teleportOnJoin send joining players to the lobby with a fresh state
 */
public record LobbySettings(GameMode gameMode, boolean teleportOnJoin) {

    public static final LobbySettings DEFAULT = new LobbySettings(GameMode.ADVENTURE, true);
}
