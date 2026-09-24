package gg.kumite.paper.storage;

import gg.kumite.core.match.CombatStats;
import gg.kumite.core.match.EndReason;
import java.util.List;
import java.util.UUID;

/**
 * A finished match as stored in {@code matches} and {@code match_players}.
 *
 * @param id         ULID
 * @param kit        kit id
 * @param arena      arena id
 * @param ranked     ranked match
 * @param season     season id (ranked only), or {@code null}
 * @param startedAt  epoch millis when the match was created
 * @param endedAt    epoch millis when it ended
 * @param winnerTeam winning team index, or {@code null} for draws and aborted matches
 * @param endReason  why it ended
 * @param players    every participant
 */
public record MatchRecord(
        String id,
        String kit,
        String arena,
        boolean ranked,
        Integer season,
        long startedAt,
        long endedAt,
        Integer winnerTeam,
        EndReason endReason,
        List<Participant> players
) {

    public MatchRecord {
        players = List.copyOf(players);
    }

    public long durationMillis() {
        return Math.max(0, endedAt - startedAt);
    }

    /**
     * One player of a match.
     *
     * @param uuid           player id
     * @param name           name at the time of the match
     * @param team           team index
     * @param ratingBefore   rating before (ranked), or {@code null}
     * @param ratingAfter    rating after (ranked), or {@code null}
     * @param stats          combat statistics
     * @param finalHealth    health at the end (0 if defeated)
     * @param finalInventory items at the end of the match (Paper item bytes), or {@code null}
     */
    public record Participant(UUID uuid, String name, int team, Integer ratingBefore, Integer ratingAfter,
                              CombatStats.Summary stats, double finalHealth, byte[] finalInventory) {
    }
}
