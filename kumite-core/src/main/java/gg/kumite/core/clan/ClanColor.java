package gg.kumite.core.clan;

import java.util.Locale;
import java.util.Optional;

/**
 * The colors a clan may give its tag: Minecraft's named text colors (the same names MiniMessage uses). Black and
 * dark gray are left out – they are unreadable on the dark chat and tab list.
 *
 * @see Clan#color()
 */
public enum ClanColor {
    RED("#FF5555"),
    DARK_RED("#AA0000"),
    GOLD("#FFAA00"),
    YELLOW("#FFFF55"),
    GREEN("#55FF55"),
    DARK_GREEN("#00AA00"),
    AQUA("#55FFFF"),
    DARK_AQUA("#00AAAA"),
    BLUE("#5555FF"),
    DARK_BLUE("#0000AA"),
    LIGHT_PURPLE("#FF55FF"),
    DARK_PURPLE("#AA00AA"),
    WHITE("#FFFFFF"),
    GRAY("#AAAAAA");

    private final String hex;

    ClanColor(String hex) {
        this.hex = hex;
    }

    /** The MiniMessage name, e.g. {@code light_purple}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** {@code #RRGGBB}, for the web pages. */
    public String hex() {
        return hex;
    }

    public static Optional<ClanColor> byId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        for (ClanColor color : values()) {
            if (color.id().equalsIgnoreCase(id.strip())) {
                return Optional.of(color);
            }
        }
        return Optional.empty();
    }
}
