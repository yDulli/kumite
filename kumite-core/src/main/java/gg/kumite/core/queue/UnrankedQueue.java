package gg.kumite.core.queue;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Unranked 1v1 queue per kit: first come, first served. A player is in at most one queue at a time.
 */
public final class UnrankedQueue {

    /**
     * A waiting player.
     *
     * @param player   player id
     * @param kit      kit id
     * @param joinedAt epoch millis of joining (kept when put back after a failed start)
     */
    public record Entry(UUID player, String kit, long joinedAt) {
    }

    /** Two players that were matched; both have left the queue. */
    public record Pair(Entry first, Entry second) {
    }

    private final Map<String, Deque<Entry>> queues = new HashMap<>();
    private final Map<UUID, Entry> entries = new HashMap<>();

    /**
     * Adds a player (switching queues if they were already waiting for another kit) and pairs the two players who
     * waited longest for this kit, if possible.
     */
    public Optional<Pair> join(UUID player, String kit, long now) {
        leave(player);
        Entry entry = new Entry(player, kit, now);
        entries.put(player, entry);
        queues.computeIfAbsent(kit, id -> new ArrayDeque<>()).addLast(entry);
        return poll(kit);
    }

    /** Removes a player from whatever queue they are in. */
    public boolean leave(UUID player) {
        Entry entry = entries.remove(player);
        if (entry == null) {
            return false;
        }
        Deque<Entry> queue = queues.get(entry.kit());
        if (queue != null) {
            queue.remove(entry);
        }
        return true;
    }

    /** Takes the two longest-waiting players of a kit, if there are two. */
    public Optional<Pair> poll(String kit) {
        Deque<Entry> queue = queues.get(kit);
        if (queue == null || queue.size() < 2) {
            return Optional.empty();
        }
        Entry first = queue.pollFirst();
        Entry second = queue.pollFirst();
        entries.remove(first.player());
        entries.remove(second.player());
        return Optional.of(new Pair(first, second));
    }

    /**
     * Puts a player back at the front of their queue, e.g. when their match could not start. Does nothing if they
     * joined a queue again in the meantime.
     */
    public void requeue(Entry entry) {
        if (entries.containsKey(entry.player())) {
            return;
        }
        entries.put(entry.player(), entry);
        queues.computeIfAbsent(entry.kit(), id -> new ArrayDeque<>()).addFirst(entry);
    }

    public Optional<Entry> entry(UUID player) {
        return Optional.ofNullable(entries.get(player));
    }

    public boolean contains(UUID player) {
        return entries.containsKey(player);
    }

    public int size(String kit) {
        Deque<Entry> queue = queues.get(kit);
        return queue == null ? 0 : queue.size();
    }

    /** Kits that currently have at least two players waiting (e.g. after a start failed). */
    public List<String> kitsReadyToPair() {
        return queues.entrySet().stream().filter(entry -> entry.getValue().size() >= 2).map(Map.Entry::getKey).toList();
    }
}
