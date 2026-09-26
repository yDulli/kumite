package gg.kumite.paper.config;

/**
 * The {@code chat} section of config.yml.
 *
 * @param format       Kumite formats the chat (texts: messages → chat.format)
 * @param rank         {@code <rank>} in the chat format, usually a PlaceholderAPI placeholder such as
 *                     {@code %luckperms_prefix%}
 * @param joinMessages Kumite's join and quit messages instead of Minecraft's
 * @param welcome      title and message for players who join
 */
public record ChatSettings(boolean format, String rank, boolean joinMessages, boolean welcome) {

    public static final ChatSettings DEFAULT = new ChatSettings(true, "%luckperms_prefix%", true, true);
}
