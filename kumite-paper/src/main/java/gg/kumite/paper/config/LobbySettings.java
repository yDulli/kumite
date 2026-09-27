package gg.kumite.paper.config;

import org.bukkit.GameMode;

/**
 * The {@code lobby} section of config.yml.
 *
 * @param gameMode       game mode of players in the lobby
 * @param teleportOnJoin send joining players to the lobby with a fresh state
 * @param protect        no damage, hunger, block changes, block or entity use, item pickup or item moving in the lobby
 * @param voidY          players below this height are brought back to the lobby
 * @param doubleJump     jump again in the air (lobby only)
 * @param alwaysDay      the lobby world stays at noon
 * @param clearWeather   the lobby world stays clear
 * @param noMobs         no mobs spawn in the lobby world
 * @param noLocatorBar   the lobby world has no locator bar (1.21.6+)
 */
public record LobbySettings(GameMode gameMode, boolean teleportOnJoin, boolean protect, int voidY, boolean doubleJump,
                            boolean alwaysDay, boolean clearWeather, boolean noMobs, boolean noLocatorBar) {

    public static final LobbySettings DEFAULT = new LobbySettings(GameMode.ADVENTURE, true, true, -80, true, true, true,
            true, true);
}
