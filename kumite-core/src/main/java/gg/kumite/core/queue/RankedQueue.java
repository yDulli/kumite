package gg.kumite.core.queue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Ranked 1v1 matchmaking per kit. Players are paired when their ratings are within both players' search windows,
 * which widen the longer they wait. The longest waiting player is served first and gets the closest opponent.
 * Not thread-safe: used on the main thread.
 */
public final class RankedQueue {

    /**
     * A waiting player.
     *
     * @param player     player id
     * @param kit        kit id
     * @param rating     rating at joining
     * @param extraRange added to the search range, e.g. for players whose rating is still uncertain
     * @param joinedAt   epoch millis
     */
    public record Entry(UUID player, String kit, int rating, int extraRange, long joinedAt) {
    }

    /** Two players to put into a match; {@code first} waited longer. */
    public record Pair(Entry first, Entry second) {
    }

    /** Decides whether two players may meet (e.g. not right after their last ranked match). */
    @FunctionalInterface
    public interface PairFilter {
        boolean allowed(UUID first, UUID second);
    }

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private SearchWindow window;

    public RankedQueue(SearchWindow window) {
        this.window = window;
    }

    /** Replaces the search window (after a reload). */
    public void window(SearchWindow window) {
        this.window = window;
    }

    public SearchWindow window() {
        return window;
    }

    /**
     * Joins the queue.
     *
     * @return {@code false} if the player is queued already
     */
    public boolean join(UUID player, String kit, int rating, long now) {
        return join(player, kit, rating, 0, now);
    }

    /**
     * Joins the queue with a wider search range (see {@link Entry#extraRange()}).
     *
     * @return {@code false} if the player is queued already
     */
    public boolean join(UUID player, String kit, int rating, int extraRange, long now) {
        return entries.putIfAbsent(player, new Entry(player, kit, rating, Math.max(0, extraRange), now)) == null;
    }

    public boolean leave(UUID player) {
        return entries.remove(player) != null;
    }

    public Optional<Entry> entry(UUID player) {
        return Optional.ofNullable(entries.get(player));
    }

    public boolean contains(UUID player) {
        return entries.containsKey(player);
    }

    public int size(String kit) {
        int size = 0;
        for (Entry entry : entries.values()) {
            if (entry.kit().equals(kit)) {
                size++;
            }
        }
        return size;
    }

    /** The rating range the player accepts right now. */
    public int range(Entry entry, long now) {
        return window.range(now - entry.joinedAt()) + entry.extraRange();
    }

    /** Pairs everyone who can be paired and removes them from the queue. */
    public List<Pair> match(long now, PairFilter filter) {
        List<Entry> waiting = new ArrayList<>(entries.values());
        waiting.sort(Comparator.comparingLong(Entry::joinedAt));
        Set<UUID> paired = new HashSet<>();
        List<Pair> pairs = new ArrayList<>();
        for (Entry entry : waiting) {
            if (paired.contains(entry.player())) {
                continue;
            }
            Entry best = null;
            int bestDifference = Integer.MAX_VALUE;
            for (Entry candidate : waiting) {
                if (candidate == entry || paired.contains(candidate.player()) || !candidate.kit().equals(entry.kit())) {
                    continue;
                }
                int difference = Math.abs(candidate.rating() - entry.rating());
                if (difference <= range(entry, now) && difference <= range(candidate, now) && difference < bestDifference
                        && filter.allowed(entry.player(), candidate.player())) {
                    best = candidate;
                    bestDifference = difference;
                }
            }
            if (best != null) {
                paired.add(entry.player());
                paired.add(best.player());
                pairs.add(new Pair(entry, best));
            }
        }
        paired.forEach(entries::remove);
        return pairs;
    }
}
