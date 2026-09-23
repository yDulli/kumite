package gg.kumite.paper;

import java.util.List;

/**
 * Outcome of {@code /kumite reload}.
 */
public sealed interface ReloadResult {

    /**
     * New config and messages are active.
     *
     * @param millis          time the reload took
     * @param warnings        number of invalid values replaced by defaults
     * @param restartRequired settings that changed but only apply after a restart
     */
    record Success(long millis, int warnings, List<String> restartRequired) implements ReloadResult {
    }

    /**
     * Nothing changed because a file is invalid.
     *
     * @param reason short explanation for the admin
     */
    record Failure(String reason) implements ReloadResult {
    }

    /** Another reload is still running. */
    record Busy() implements ReloadResult {
    }
}
