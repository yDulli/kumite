package gg.kumite.paper.storage;

import gg.kumite.core.clan.ClanWarTally;
import java.util.List;
import java.util.UUID;

/**
 * A finished clan war as it is stored.
 *
 * @param firstClan  the first (challenging) clan's id, {@code null} once it was disbanded
 * @param secondClan the second clan's id, {@code null} once it was disbanded
 */
public record ClanWarRecord(String id, Long firstClan, String firstTag, String firstName, Long secondClan,
                            String secondTag, String secondName, String kit, int firstPoints, int secondPoints,
                            ClanWarTally.Outcome outcome, double firstRatingBefore, double firstRatingAfter,
                            double secondRatingBefore, double secondRatingAfter, long startedAt, long endedAt,
                            List<Duel> duels) {

    public ClanWarRecord {
        duels = List.copyOf(duels);
    }

    /**
     * One duel of the war.
     *
     * @param match  the stored match, {@code null} if the duel never started
     * @param result from the first clan's view
     */
    public record Duel(String match, UUID first, String firstName, UUID second, String secondName,
                       ClanWarTally.Duel result) {
    }
}
