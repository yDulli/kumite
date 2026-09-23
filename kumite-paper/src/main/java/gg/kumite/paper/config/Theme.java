package gg.kumite.paper.config;

import net.kyori.adventure.text.format.TextColor;

/**
 * Brand colors behind the theme tags in messages.
 */
public record Theme(TextColor primary, TextColor accent, TextColor text, TextColor muted, TextColor success,
                    TextColor error) {

    /** Kumite's brand colors. */
    public static final Theme DEFAULT = new Theme(
            TextColor.color(0xE5484D),
            TextColor.color(0xF5C542),
            TextColor.color(0xF2F2F2),
            TextColor.color(0x8B8B8B),
            TextColor.color(0x22C55E),
            TextColor.color(0xE5484D));
}
