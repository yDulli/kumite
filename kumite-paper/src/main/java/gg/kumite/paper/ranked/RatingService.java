package gg.kumite.paper.ranked;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.rating.Belt;
import gg.kumite.core.rating.BeltLadder;
import gg.kumite.core.rating.OpponentHistory;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.rating.RatingCalculator;
import gg.kumite.core.stats.KitStats;
import gg.kumite.paper.config.RankedSettings;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.MatchRepository;
import gg.kumite.paper.storage.RatingRepository;
import gg.kumite.paper.storage.Season;
import gg.kumite.paper.storage.StatsRepository;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.bukkit.Bukkit;

/**
 * Ratings and kit stats of online players, kept in memory for the active season (loaded when they join, so no
 * gameplay code ever waits for the database), and the rating calculation after ranked matches.
 */
public final class RatingService {

    /**
     * How a ranked match changed a player.
     *
     * @param factor share of the rating change that counted (less against repeated opponents)
     */
    public record Change(UUID player, PlayerRating before, PlayerRating after, Belt beltBefore, Belt beltAfter,
                         double factor) {

        public int delta() {
            return after.displayRating() - before.displayRating();
        }

        /** The last placement game was just played. */
        public boolean justPlaced() {
            return !before.isPlaced() && after.isPlaced();
        }
    }

    private final RatingRepository ratings;
    private final StatsRepository stats;
    private final MatchRepository matches;
    private final SeasonService seasons;
    private final Supplier<RankedSettings> settings;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    // Concurrent: PlaceholderAPI may read these from other threads; they are only written on the main thread.
    private final Map<UUID, Map<String, PlayerRating>> ratingCache = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, KitStats>> statsCache = new ConcurrentHashMap<>();
    private RatingCalculator calculator;
    private OpponentHistory history;
    private RankedSettings applied;

    public RatingService(RatingRepository ratings, StatsRepository stats, MatchRepository matches,
                         SeasonService seasons, Supplier<RankedSettings> settings, PaperScheduler scheduler,
                         KumiteLogger log) {
        this.ratings = ratings;
        this.stats = stats;
        this.matches = matches;
        this.seasons = seasons;
        this.settings = settings;
        this.scheduler = scheduler;
        this.log = log;
    }

    /** Applies ranked.yml and loads the recent ranked games for the repeated-opponent protection. */
    public void start() {
        apply();
        seasons.onChange(this::reloadOnline);
    }

    /** Re-reads the settings (after /kumite reload). */
    public void apply() {
        RankedSettings current = settings.get();
        if (current.equals(applied)) {
            return;
        }
        applied = current;
        calculator = new RatingCalculator(current.rules());
        OpponentHistory fresh = new OpponentHistory(current.repeatWindow().toMillis(), current.repeatFactors());
        history = fresh;
        matches.rankedPairsSince(System.currentTimeMillis() - current.repeatWindow().toMillis())
                .whenCompleteAsync((pairs, error) -> {
                    if (error != null) {
                        log.warn("Could not load recent ranked games: " + error.getMessage());
                        return;
                    }
                    pairs.forEach(pair -> fresh.record(pair.first(), pair.second(), pair.endedAt()));
                    log.debug(DebugCategory.GENERAL, () -> "Loaded " + pairs.size() + " recent ranked game(s)");
                }, scheduler.syncExecutor());
    }

    public BeltLadder belts() {
        return settings.get().belts();
    }

    /** The rating of a player who never played a kit in this season. */
    public PlayerRating fresh() {
        return settings.get().rules().newPlayer();
    }

    /** Placement games per season. */
    public int placements() {
        return settings.get().rules().placements();
    }

    public Belt belt(PlayerRating rating) {
        return belts().belt(rating.rating());
    }

    /** Loads a player's ratings (active season) and stats. Completes on the main thread. */
    public CompletableFuture<Void> load(UUID player) {
        Season season = seasons.active().orElse(null);
        record Loaded(Map<String, PlayerRating> ratings, Map<String, KitStats> stats) {
        }
        // After pending match results: a player rejoining right after a match must not load their old rating.
        return matches.flushed().thenCompose(ignored -> {
            CompletableFuture<Map<String, PlayerRating>> loadedRatings = season == null
                    ? CompletableFuture.completedFuture(Map.of())
                    : ratings.load(player, season.id());
            return loadedRatings.thenCombine(stats.load(player), Loaded::new);
        }).thenAcceptAsync(loaded -> {
            if (Bukkit.getPlayer(player) != null) {
                ratingCache.put(player, new ConcurrentHashMap<>(loaded.ratings()));
                statsCache.put(player, new ConcurrentHashMap<>(loaded.stats()));
            }
        }, scheduler.syncExecutor()).exceptionally(error -> {
            log.warn("Could not load the ratings of " + player + ": " + error.getMessage());
            return null;
        });
    }

    public void unload(UUID player) {
        ratingCache.remove(player);
        statsCache.remove(player);
    }

    public boolean isLoaded(UUID player) {
        return ratingCache.containsKey(player);
    }

    /** The player's rating in a kit this season (a fresh one if they never played it). */
    public PlayerRating rating(UUID player, String kit) {
        Map<String, PlayerRating> kits = ratingCache.get(player);
        PlayerRating rating = kits == null ? null : kits.get(kit);
        return rating != null ? rating : settings.get().rules().newPlayer();
    }

    public KitStats stats(UUID player, String kit) {
        Map<String, KitStats> kits = statsCache.get(player);
        return kits == null ? KitStats.EMPTY : kits.getOrDefault(kit, KitStats.EMPTY);
    }

    public Map<String, KitStats> stats(UUID player) {
        return Map.copyOf(statsCache.getOrDefault(player, Map.of()));
    }

    /** Whether two players may be paired in ranked now (not right after their last ranked game). */
    public boolean canMeet(UUID first, UUID second, long now) {
        return !history.playedWithin(first, second, now, settings.get().rematchCooldown().toMillis());
    }

    /**
     * Rates a finished ranked 1v1 and updates the cached ratings of online players.
     *
     * @param season     season the match was played in (the cache is only updated if it is still active)
     * @param firstScore result of {@code first}
     */
    public Change[] rate(int season, String kit, UUID first, PlayerRating firstBefore, UUID second,
                         PlayerRating secondBefore, RatingCalculator.Score firstScore, long now) {
        double factor = history.factor(first, second, now);
        RatingCalculator.Outcome outcome = calculator.rate(firstBefore, secondBefore, firstScore, factor, now);
        history.record(first, second, now);
        history.prune(now);
        if (seasons.active().map(Season::id).orElse(-1) == season) {
            cache(first, kit, outcome.first());
            cache(second, kit, outcome.second());
        }
        BeltLadder ladder = belts();
        return new Change[] {
            new Change(first, firstBefore, outcome.first(), ladder.belt(firstBefore.rating()),
                    ladder.belt(outcome.first().rating()), factor),
            new Change(second, secondBefore, outcome.second(), ladder.belt(secondBefore.rating()),
                    ladder.belt(outcome.second().rating()), factor)
        };
    }

    /** Adds a match to the cached kit stats of an online player (the database is updated with the match record). */
    public void recordStats(UUID player, String kit, KitStats.Result result, int kills, int deaths) {
        Map<String, KitStats> kits = statsCache.get(player);
        if (kits != null) {
            kits.merge(kit, KitStats.EMPTY.after(result, kills, deaths), (old, ignored) -> old.after(result, kills, deaths));
        }
    }

    private void cache(UUID player, String kit, PlayerRating rating) {
        Map<String, PlayerRating> kits = ratingCache.get(player);
        if (kits != null) {
            kits.put(kit, rating);
        }
    }

    /** After a season change: everyone online gets their ratings of the new season. */
    private void reloadOnline() {
        ratingCache.clear();
        for (org.bukkit.entity.Player player : Bukkit.getOnlinePlayers()) {
            load(player.getUniqueId());
        }
    }
}
