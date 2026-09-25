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
 * @param rounds       best of how many rounds (odd, 1–9)
 * @param rules        gameplay rules
 * @param kitRoom      players may add extra items from the kit's item pool in the kit editor
 */
public record Kit(
        String id,
        String displayName,
        String icon,
        boolean ranked,
        Set<String> arenaTags,
        WinCondition winCondition,
        int rounds,
        KitRules rules,
        boolean kitRoom
) {

    public static final int MAX_ROUNDS = 9;
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");

    public Kit {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Kit ids use 1-32 lower-case letters, digits, '-' or '_': " + id);
        }
        if (rounds < 1 || rounds > MAX_ROUNDS || rounds % 2 == 0) {
            throw new IllegalArgumentException("rounds must be odd, from 1 to " + MAX_ROUNDS);
        }
        arenaTags = Set.copyOf(arenaTags);
    }

    /** A kit without kit room. */
    public Kit(String id, String displayName, String icon, boolean ranked, Set<String> arenaTags,
               WinCondition winCondition, int rounds, KitRules rules) {
        this(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, false);
    }

    /** A new kit with default settings. */
    public static Kit create(String id, String icon) {
        String name = id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1);
        return new Kit(id, "<primary>" + name, icon, false, Set.of("classic"), WinCondition.DEATH, 1, KitRules.DEFAULT);
    }

    public static boolean isValidId(String id) {
        return ID.matcher(id).matches();
    }

    public Kit withRules(KitRules rules) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withIcon(String icon) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withRanked(boolean ranked) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withArenaTags(Set<String> arenaTags) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withWinCondition(WinCondition winCondition) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withRounds(int rounds) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withDisplayName(String displayName) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }

    public Kit withKitRoom(boolean kitRoom) {
        return new Kit(id, displayName, icon, ranked, arenaTags, winCondition, rounds, rules, kitRoom);
    }
}
