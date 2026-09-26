package gg.kumite.core.text;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text styling applied to MiniMessage strings before they are parsed: theme gradients ({@code <brand>…</brand>}
 * become {@code <gradient:…>…</gradient>}) and the small-caps font ("ᴋᴜᴍɪᴛᴇ").
 *
 * <p>Small caps only touch text outside of tags, so placeholders ({@code <player>}), colors and click actions stay
 * intact, and values inserted by placeholders (player names) are never converted. Commands ({@code /leave}) are
 * kept as they are, so players can still type what they read. Letters without a small-caps form (digits, umlauts)
 * stay unchanged.
 */
public final class TextStyle {

    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
    private static final Pattern TAG = Pattern.compile("<(/?)([a-z0-9_-]+)>");

    private TextStyle() {
    }

    /** One letter in small caps; everything else unchanged. */
    public static char smallCaps(char c) {
        char lower = Character.toLowerCase(c);
        int index = lower < 128 ? LETTERS.indexOf(lower) : -1;
        return index < 0 ? c : SMALL_CAPS.charAt(index);
    }

    /**
     * Converts the text of a MiniMessage string to small caps. Tags ({@code <…>}), escaped characters
     * ({@code \<}) and words starting with {@code /} stay as they are.
     */
    public static String smallCaps(String miniMessage) {
        StringBuilder result = new StringBuilder(miniMessage.length());
        boolean command = false;
        int i = 0;
        while (i < miniMessage.length()) {
            char c = miniMessage.charAt(i);
            if (c == '\\' && i + 1 < miniMessage.length()) {
                result.append(c).append(miniMessage.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '<') {
                int end = tagEnd(miniMessage, i);
                if (end > i) {
                    result.append(miniMessage, i, end + 1);
                    i = end + 1;
                    continue;
                }
            }
            if (c == '/' && (i == 0 || isBoundary(miniMessage.charAt(i - 1)))) {
                command = true;
            } else if (Character.isWhitespace(c)) {
                command = false;
            }
            result.append(command ? c : smallCaps(c));
            i++;
        }
        return result.toString();
    }

    /**
     * Replaces gradient tags: {@code <name>} becomes {@code <gradient:#a:#b>} and {@code </name>} becomes
     * {@code </gradient>} for every name in {@code gradients}. Other tags stay as they are.
     */
    public static String gradients(String miniMessage, Map<String, List<String>> gradients) {
        if (gradients.isEmpty() || miniMessage.indexOf('<') < 0) {
            return miniMessage;
        }
        Matcher matcher = TAG.matcher(miniMessage);
        StringBuilder result = new StringBuilder(miniMessage.length() + 32);
        while (matcher.find()) {
            List<String> colors = gradients.get(matcher.group(2));
            String replacement;
            if (colors == null) {
                replacement = matcher.group();
            } else if (matcher.group(1).isEmpty()) {
                replacement = "<gradient:" + String.join(":", colors) + ">";
            } else {
                replacement = "</gradient>";
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /** Index of the {@code >} closing the tag that starts at {@code start}, or -1 if it is not a tag. */
    private static int tagEnd(String text, int start) {
        char quote = 0;
        for (int i = start + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '>') {
                return i;
            } else if (c == '<' || c == '\n') {
                return -1;
            }
        }
        return -1;
    }

    private static boolean isBoundary(char c) {
        return Character.isWhitespace(c) || c == '[' || c == '(' || c == '>' || c == '"' || c == '\'';
    }
}
