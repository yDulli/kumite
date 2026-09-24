package gg.kumite.paper.ranked;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.config.RankedSettings;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.RatingRepository;
import gg.kumite.paper.storage.RatingRepository.LeaderboardEntry;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Leaderboards per kit and season, cached in memory and refreshed in the background – menus and placeholders never
 * wait for the database. Positions of players outside the cached top are looked up (and cached) on demand.
 */
public final class LeaderboardService {

    /**
     * A loaded leaderboard.
     *
     * @param placed   number of placed players in total
     * @param loadedAt epoch millis
     */
    public record Board(int season, String kit, List<LeaderboardEntry> entries, int placed, long loadedAt) {
    }

    private record Key(int season, String kit) {
    }

    private record Position(int position, long loadedAt) {
    }

    private final RatingRepository ratings;
    private final Supplier<RankedSettings> settings;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    // Concurrent: PlaceholderAPI may read from other threads.
    private final Map<Key, Board> boards = new ConcurrentHashMap<>();
    private final Set<Key> loading = ConcurrentHashMap.newKeySet();
    private final Map<Key, Map<UUID, Position>> positions = new ConcurrentHashMap<>();
    private final Set<Key> stale = ConcurrentHashMap.newKeySet();

    public LeaderboardService(RatingRepository ratings, Supplier<RankedSettings> settings, PaperScheduler scheduler,
                              KumiteLogger log) {
        this.ratings = ratings;
        this.settings = settings;
        this.scheduler = scheduler;
        this.log = log;
    }

    /** The cached leaderboard (possibly a little old); starts loading it when missing or outdated. */
    public Optional<Board> board(int season, String kit) {
        Key key = new Key(season, kit);
        Board board = boards.get(key);
        if (board == null || stale.contains(key) || isOld(board.loadedAt())) {
            refresh(key);
        }
        return Optional.ofNullable(board);
    }

    /** Loads a leaderboard now. Completes on the main thread. */
    public CompletableFuture<Board> load(int season, String kit) {
        Key key = new Key(season, kit);
        long started = System.nanoTime();
        int size = settings.get().leaderboardSize();
        return ratings.top(season, kit, size).thenCombine(ratings.placed(season, kit), (entries, placed) ->
                new Board(season, kit, entries, placed, System.currentTimeMillis())
        ).thenApplyAsync(board -> {
            boards.put(key, board);
            stale.remove(key);
            positions.remove(key);
            loading.remove(key);
            log.debug(DebugCategory.STORAGE, () -> "Leaderboard " + kit + " (season " + season + "): "
                    + board.entries().size() + " of " + board.placed() + " in " + (System.nanoTime() - started) / 1_000_000 + " ms");
            return board;
        }, scheduler.syncExecutor());
    }

    private void refresh(Key key) {
        if (loading.add(key)) {
            load(key.season(), key.kit()).exceptionally(error -> {
                scheduler.runSync(() -> loading.remove(key));
                log.warn("Could not load the " + key.kit() + " leaderboard: " + error.getMessage());
                return null;
            });
        }
    }

    /** A ranked result changed the leaderboard: reload it on its next use. */
    public void changed(int season, String kit) {
        Key key = new Key(season, kit);
        stale.add(key);
        positions.remove(key);
    }

    /** Forget everything (season change). */
    public void clear() {
        boards.clear();
        positions.clear();
        stale.clear();
    }

    /**
     * A placed player's position (1 = best), from the cached board or an earlier lookup; empty while unknown (a
     * lookup is started).
     */
    public OptionalInt position(UUID player, int season, String kit, double rating) {
        Key key = new Key(season, kit);
        Board board = board(season, kit).orElse(null);
        if (board != null) {
            for (LeaderboardEntry entry : board.entries()) {
                if (entry.player().equals(player)) {
                    return OptionalInt.of(entry.position());
                }
            }
        }
        Position known = positions.getOrDefault(key, Map.of()).get(player);
        if (known == null || isOld(known.loadedAt())) {
            ratings.position(season, kit, rating).thenAcceptAsync(position -> positions
                    .computeIfAbsent(key, ignored -> new ConcurrentHashMap<>())
                    .put(player, new Position(position, System.currentTimeMillis())), scheduler.syncExecutor());
        }
        return known == null ? OptionalInt.empty() : OptionalInt.of(known.position());
    }

    private boolean isOld(long loadedAt) {
        return System.currentTimeMillis() - loadedAt > settings.get().leaderboardRefresh().toMillis();
    }
}
