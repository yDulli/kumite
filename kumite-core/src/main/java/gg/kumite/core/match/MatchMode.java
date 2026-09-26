package gg.kumite.core.match;

import java.util.Optional;

/**
 * How the teams of a match came about.
 */
public enum MatchMode {
    /** One against one (queue or duel). */
    SOLO("1v1"),
    /** Two against two from the 2v2 queue. */
    DUO("2v2"),
    /** One party against another. */
    PARTY("party"),
    /** A party split into two teams. */
    SPLIT("split"),
    /** A party where everyone fights everyone. */
    FFA("ffa"),
    /** Against a practice bot (never stored). */
    BOT("bot");

    private final String id;

    MatchMode(String id) {
        this.id = id;
    }

    /** Stored in {@code matches.mode}. */
    public String id() {
        return id;
    }

    public static Optional<MatchMode> byId(String id) {
        for (MatchMode mode : values()) {
            if (mode.id.equals(id)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
