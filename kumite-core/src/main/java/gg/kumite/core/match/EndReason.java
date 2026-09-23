package gg.kumite.core.match;

import java.util.Locale;

/**
 * Why a match ended. Stored with every match record.
 */
public enum EndReason {
    /** A team won the required number of rounds by defeating the other. */
    VICTORY,
    /** A player left (quit, /leave) – the other team wins. */
    FORFEIT,
    /** The maximum duration was reached – draw. */
    TIMEOUT,
    /** The server stopped or the arena failed – no result. */
    ABORTED;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
