package gg.kumite.core.web;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Checks everything a web request brings in (path parts, query values) before it gets anywhere near the database
 * or the file system. Anything that does not match is rejected, never repaired.
 */
public final class WebInput {

    /** Minecraft names: 3–16 letters, digits or underscores (older accounts may be shorter). */
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern UUID_TEXT = Pattern.compile(
            "[0-9a-fA-F]{8}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{12}");
    /** Match ids are ULIDs: 26 characters of Crockford base 32. */
    private static final Pattern MATCH_ID = Pattern.compile("[0-9A-HJKMNP-TV-Z]{26}");
    private static final Pattern KIT_ID = Pattern.compile("[a-z0-9_-]{1,32}");
    /** Clan tags: 2–5 letters or digits. */
    private static final Pattern CLAN_TAG = Pattern.compile("[A-Za-z0-9]{2,5}");
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,9}");
    /** Files of the web build: /assets/name.hash.js and a few files at the top level. */
    private static final Pattern ASSET = Pattern.compile("/assets/[A-Za-z0-9_.-]{1,128}");
    private static final Pattern TOP_LEVEL_FILE = Pattern.compile("/[A-Za-z0-9_-]{1,64}\\.(svg|png|ico|txt|webmanifest)");

    private WebInput() {
    }

    /** A player name or a UUID (with or without dashes). */
    public static boolean isPlayer(String text) {
        return text != null && (PLAYER_NAME.matcher(text).matches() || UUID_TEXT.matcher(text).matches());
    }

    /** The UUID, if the text is one (with or without dashes). */
    public static Optional<UUID> uuid(String text) {
        if (text == null || !UUID_TEXT.matcher(text).matches()) {
            return Optional.empty();
        }
        String plain = text.replace("-", "");
        return Optional.of(UUID.fromString(plain.substring(0, 8) + "-" + plain.substring(8, 12) + "-"
                + plain.substring(12, 16) + "-" + plain.substring(16, 20) + "-" + plain.substring(20)));
    }

    public static boolean isMatchId(String text) {
        return text != null && MATCH_ID.matcher(text).matches();
    }

    public static boolean isKit(String text) {
        return text != null && KIT_ID.matcher(text).matches();
    }

    public static boolean isClanTag(String text) {
        return text != null && CLAN_TAG.matcher(text).matches();
    }

    /** A non-negative number that fits an int, or empty. */
    public static OptionalInt number(String text) {
        return text != null && NUMBER.matcher(text).matches() ? OptionalInt.of(Integer.parseInt(text))
                : OptionalInt.empty();
    }

    /** Whether a request path names a file of the web build (no directories, no "..", no odd characters). */
    public static boolean isStaticFile(String path) {
        return path != null && (ASSET.matcher(path).matches() && !path.contains(".."))
                || path != null && TOP_LEVEL_FILE.matcher(path).matches();
    }
}
