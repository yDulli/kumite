package gg.kumite.core.kit;

import java.util.Locale;
import java.util.Optional;

/**
 * How a round of a kit is won.
 */
public enum WinCondition {
    /** The opponent dies. */
    DEATH,
    /** The opponent falls out of the arena (Sumo). */
    FALL,
    /** The first to land a number of hits wins; hits do no damage (Boxing, see {@link KitRules#hitsToWin()}). */
    HITS;

    /** Lower-case identifier used in kit files and commands. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<WinCondition> byId(String id) {
        for (WinCondition condition : values()) {
            if (condition.id().equalsIgnoreCase(id.strip())) {
                return Optional.of(condition);
            }
        }
        return Optional.empty();
    }
}
