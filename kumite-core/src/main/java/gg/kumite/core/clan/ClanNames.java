package gg.kumite.core.clan;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rules for clan tags and names. Tags are short (shown in chat and the tab list) and unique regardless of case; names
 * are what the menus and web pages show.
 */
public final class ClanNames {

    public static final int TAG_MIN = 2;
    public static final int TAG_MAX = 5;
    public static final int NAME_MIN = 3;
    public static final int NAME_MAX = 24;

    private static final Pattern TAG = Pattern.compile("[A-Za-z0-9]+");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9 _-]*[A-Za-z0-9])?");

    /** Words of the /clan command a tag can't be (e.g. "/clan war join"). */
    private static final Set<String> RESERVED = Set.of("join", "deny", "top", "info", "chat");

    /** Why a tag or name is not allowed. */
    public enum Problem {
        TAG_LENGTH, TAG_CHARACTERS, TAG_RESERVED, NAME_LENGTH, NAME_CHARACTERS
    }

    private ClanNames() {
    }

    public static Optional<Problem> checkTag(String tag) {
        if (tag.length() < TAG_MIN || tag.length() > TAG_MAX) {
            return Optional.of(Problem.TAG_LENGTH);
        }
        if (!TAG.matcher(tag).matches()) {
            return Optional.of(Problem.TAG_CHARACTERS);
        }
        return RESERVED.contains(key(tag)) ? Optional.of(Problem.TAG_RESERVED) : Optional.empty();
    }

    public static Optional<Problem> checkName(String name) {
        if (name.length() < NAME_MIN || name.length() > NAME_MAX) {
            return Optional.of(Problem.NAME_LENGTH);
        }
        // Letters, digits, spaces, "_" and "-", no double spaces, starting and ending with a letter or digit.
        return NAME.matcher(name).matches() && !name.contains("  ")
                ? Optional.empty() : Optional.of(Problem.NAME_CHARACTERS);
    }

    /** What makes two tags or names the same: case does not count. */
    public static String key(String tagOrName) {
        return tagOrName.toLowerCase(Locale.ROOT);
    }
}
