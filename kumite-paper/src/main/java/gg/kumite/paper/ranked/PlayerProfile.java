package gg.kumite.paper.ranked;

import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.stats.KitStats;
import gg.kumite.paper.storage.MatchRepository.HistoryEntry;
import gg.kumite.paper.storage.Season;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything the stats menu shows about a player.
 *
 * @param stats   all-time stats by kit
 * @param ratings ratings of the active season by kit
 * @param season  the active season, or {@code null} between seasons
 * @param history latest matches, newest first
 */
public record PlayerProfile(UUID uuid, String name, Map<String, KitStats> stats, Map<String, PlayerRating> ratings,
                            Season season, List<HistoryEntry> history) {

    public PlayerProfile {
        stats = Map.copyOf(stats);
        ratings = Map.copyOf(ratings);
        history = List.copyOf(history);
    }

    /** All kits together. */
    public KitStats total() {
        return stats.values().stream().reduce(KitStats.EMPTY, KitStats::plus);
    }
}
