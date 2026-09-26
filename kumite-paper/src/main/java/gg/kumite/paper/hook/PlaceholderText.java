package gg.kumite.paper.hook;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.entity.Player;

/**
 * Fills PlaceholderAPI placeholders into a text. Only loaded when PlaceholderAPI is installed.
 */
public final class PlaceholderText {

    private PlaceholderText() {
    }

    public static String apply(Player player, String text) {
        return PlaceholderAPI.setPlaceholders(player, text);
    }
}
