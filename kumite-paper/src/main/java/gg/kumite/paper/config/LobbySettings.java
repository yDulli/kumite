package gg.kumite.paper.config;

import org.bukkit.GameMode;

/**
 * The {@code lobby} section of config.yml.
 *
 * @param gameMode       game mode of players in the lobby
 * @param teleportOnJoin send joining players to the lobby with a fresh state
 * @param protect        no damage, hunger, block changes or item moving in the lobby
 * @param voidY          players below this height are brought back to the lobby
 */
public record LobbySettings(GameMode gameMode, boolean teleportOnJoin, boolean protect, int voidY) {

    public static final LobbySettings DEFAULT = new LobbySettings(GameMode.ADVENTURE, true, true, -80);
}
