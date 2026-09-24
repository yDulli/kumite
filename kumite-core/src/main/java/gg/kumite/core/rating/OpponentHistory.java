package gg.kumite.core.rating;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Recent ranked games between pairs of players, for the protection against boosting: a short block before the same
 * two players can meet again and a smaller rating change for repeated opponents. Not thread-safe (main thread).
 */
public final class OpponentHistory {

    private record PairKey(UUID low, UUID high) {

        static PairKey of(UUID a, UUID b) {
            return a.compareTo(b) <= 0 ? new PairKey(a, b) : new PairKey(b, a);
        }
    }

    private final Map<PairKey, Deque<Long>> games = new HashMap<>();
    private final long keepMillis;
    private final List<Double> factors;

    /**
     * @param keepMillis how long games count as "recent" for the rating factor
     * @param factors    share of the rating change for the 1st, 2nd, 3rd … recent game; the last value repeats
     */
    public OpponentHistory(long keepMillis, List<Double> factors) {
        if (keepMillis < 0 || factors.isEmpty()) {
            throw new IllegalArgumentException("Need a non-negative window and at least one factor");
        }
        for (double factor : factors) {
            if (factor < 0 || factor > 1) {
                throw new IllegalArgumentException("Factors must be between 0 and 1: " + factor);
            }
        }
        this.keepMillis = keepMillis;
        this.factors = List.copyOf(factors);
    }

    /** Records a finished ranked game. */
    public void record(UUID a, UUID b, long time) {
        games.computeIfAbsent(PairKey.of(a, b), key -> new ArrayDeque<>()).addLast(time);
    }

    /** Ranked games between the two within the window before {@code now}. */
    public int recentGames(UUID a, UUID b, long now) {
        Deque<Long> times = games.get(PairKey.of(a, b));
        if (times == null) {
            return 0;
        }
        int count = 0;
        for (long time : times) {
            if (now - time < keepMillis) {
                count++;
            }
        }
        return count;
    }

    /** Share of the rating change for the next game between the two. */
    public double factor(UUID a, UUID b, long now) {
        int previous = recentGames(a, b, now);
        return factors.get(Math.min(previous, factors.size() - 1));
    }

    /** Whether the two played ranked within {@code cooldownMillis} before {@code now}. */
    public boolean playedWithin(UUID a, UUID b, long now, long cooldownMillis) {
        Deque<Long> times = games.get(PairKey.of(a, b));
        return times != null && !times.isEmpty() && now - times.peekLast() < cooldownMillis;
    }

    /** Forgets games older than the window. */
    public void prune(long now) {
        for (Iterator<Deque<Long>> it = games.values().iterator(); it.hasNext(); ) {
            Deque<Long> times = it.next();
            while (!times.isEmpty() && now - times.peekFirst() >= keepMillis) {
                times.pollFirst();
            }
            if (times.isEmpty()) {
                it.remove();
            }
        }
    }

    public int pairs() {
        return games.size();
    }
}
