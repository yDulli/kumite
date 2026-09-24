package gg.kumite.paper.storage;

import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.stats.KitStats;
import java.util.List;
import java.util.UUID;

/**
 * Everything a finished match changes in the database, written in one transaction.
 *
 * @param record  the match record
 * @param ratings new ratings (ranked matches only)
 * @param stats   one entry per player whose kit stats change
 */
public record MatchResult(MatchRecord record, List<RatingWrite> ratings, List<StatsWrite> stats) {

    public MatchResult {
        ratings = List.copyOf(ratings);
        stats = List.copyOf(stats);
    }

    /** A player's new rating in a kit and season. */
    public record RatingWrite(UUID player, String kit, int season, PlayerRating rating) {
    }

    /** One match added to a player's kit stats. */
    public record StatsWrite(UUID player, String kit, KitStats.Result result, int kills, int deaths) {
    }
}
