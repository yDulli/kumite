package gg.kumite.paper.config;

import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.format.TextColor;

/**
 * Brand colors behind the theme tags in messages, the gradient tags ({@code <brand>…</brand>}) and the small-caps
 * font.
 *
 * @param gradients gradient tags by name, each with at least two {@code #RRGGBB} colors
 * @param smallCaps write player-facing texts in the small-caps font ("ᴋᴜᴍɪᴛᴇ")
 */
public record Theme(TextColor primary, TextColor accent, TextColor text, TextColor muted, TextColor success,
                    TextColor error, Map<String, List<String>> gradients, boolean smallCaps) {

    /** Kumite's gradients (lower-case hex, as parsed): headlines, gold highlights, wins, losses and cool accents. */
    public static final Map<String, List<String>> DEFAULT_GRADIENTS = Map.of(
            "brand", List.of("#ff416c", "#ff8a3d"),
            "shine", List.of("#f7971e", "#ffe259"),
            "victory", List.of("#22c55e", "#a8e063"),
            "defeat", List.of("#cb2d3e", "#ef473a"),
            "frost", List.of("#4facfe", "#00f2fe"));

    /** Kumite's brand colors. */
    public static final Theme DEFAULT = new Theme(
            TextColor.color(0xE5484D),
            TextColor.color(0xF5C542),
            TextColor.color(0xF2F2F2),
            TextColor.color(0x8B8B8B),
            TextColor.color(0x22C55E),
            TextColor.color(0xE5484D),
            DEFAULT_GRADIENTS,
            true);

    public Theme {
        gradients = Map.copyOf(gradients);
    }

    /** The same colors without gradients and small caps (e.g. for tests). */
    public Theme(TextColor primary, TextColor accent, TextColor text, TextColor muted, TextColor success,
                 TextColor error) {
        this(primary, accent, text, muted, success, error, Map.of(), false);
    }
}
