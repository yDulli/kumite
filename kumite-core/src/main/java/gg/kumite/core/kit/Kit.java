package gg.kumite.core.kit;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A kit's settings. Its items are platform data and live next to it (see the Paper kit service).
 *
 * @param id           unique, lower-case id, also the file name
 * @param displayName  MiniMessage name shown to players
 * @param icon         material key of the menu icon, e.g. {@code splash_potion}
 * @param ranked       has a ranked queue
 * @param arenaTags    arenas with at least one of these tags can host the kit
 * @param winCondition how a round is won
 * @param rules        gameplay rules
 */
public record Kit(
        String id,
        String displayName,
        String icon,
        boolean ranked,
        Set<String> arenaTags,
        WinCondition winCondition,
        KitRules rules
) {

    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");

    public Kit {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Kit ids use 1-32 lower-case letters, digits, '-' or '_': " + id);
        }
        arenaTags = Set.copyOf(arenaTags);
    }

    /** A new kit with default settings. */
    public static Kit create(String id, String icon) {
        String name = id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1);
        return new Kit(id, "<primary>" + name, icon, false, Set.of("classic"), WinCondition.DEATH, KitRules.DEFAULT);
    }

    public static boolean isValidId(String id) {
        return ID.matcher(id).matches();
    }

    public Kit withRules(KitRules rules) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rules);
    }

    public Kit withIcon(String icon) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rules);
    }

    public Kit withRanked(boolean ranked) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rules);
    }

    public Kit withArenaTags(Set<String> arenaTags) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rules);
    }

    public Kit withWinCondition(WinCondition winCondition) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rules);
    }

    public Kit withDisplayName(String displayName) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rules);
    }
}
