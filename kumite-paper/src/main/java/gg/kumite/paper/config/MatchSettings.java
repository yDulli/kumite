package gg.kumite.paper.config;

import java.time.Duration;

/**
 * The {@code matches} section of config.yml.
 *
 * @param countdown   seconds counted down before each round
 * @param roundDelay  pause between two rounds of a best-of match
 * @param endDelay    time after the end before players return to the lobby
 * @param pingLimit   highest ping (ms) allowed to join a queue, 0 = no limit
 * @param duelTimeout how long a duel request stays open
 * @param link        match page URL with {@code {id}}, empty for none
 */
public record MatchSettings(int countdown, Duration roundDelay, Duration endDelay, int pingLimit,
                            Duration duelTimeout, String link) {

    public static final MatchSettings DEFAULT = new MatchSettings(3, Duration.ofSeconds(3), Duration.ofSeconds(3), 0,
            Duration.ofSeconds(60), "");

    /** The match page of a match, or {@code null} if no link is configured. */
    public String linkFor(String matchId) {
        return link.isBlank() ? null : link.replace("{id}", matchId);
    }
}
