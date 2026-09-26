package gg.kumite.core.queue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Queue for team matches of a fixed size (2v2) per kit. Players join alone or as a group (a party); groups are
 * never split. Two full teams are formed from the groups that waited longest.
 */
public final class TeamQueue {

    /** Groups considered per match attempt (the longest-waiting ones). */
    private static final int SEARCH_WINDOW = 24;

    /**
     * A waiting group.
     *
     * @param id       group id (e.g. the party id, or the player id for a single player)
     * @param members  the players, all in the same team
     * @param kit      kit id
     * @param joinedAt epoch millis of joining
     */
    public record Group(UUID id, List<UUID> members, String kit, long joinedAt) {

        public Group {
            members = List.copyOf(members);
        }
    }

    /** Two full teams, each made of one or more groups; all of them have left the queue. */
    public record Match(List<Group> first, List<Group> second) {

        public List<UUID> firstPlayers() {
            return first.stream().flatMap(group -> group.members().stream()).toList();
        }

        public List<UUID> secondPlayers() {
            return second.stream().flatMap(group -> group.members().stream()).toList();
        }
    }

    private final int teamSize;
    private final Map<String, List<Group>> queues = new HashMap<>();
    private final Map<UUID, Group> byPlayer = new LinkedHashMap<>();

    public TeamQueue(int teamSize) {
        if (teamSize < 1) {
            throw new IllegalArgumentException("teamSize must be positive");
        }
        this.teamSize = teamSize;
    }

    public int teamSize() {
        return teamSize;
    }

    /**
     * Adds a group (its members leave any other queue entry first) and forms a match for the kit if possible.
     *
     * @throws IllegalArgumentException if the group is empty or bigger than a team
     */
    public Optional<Match> join(UUID id, List<UUID> members, String kit, long now) {
        if (members.isEmpty() || members.size() > teamSize) {
            throw new IllegalArgumentException("A group must have 1 to " + teamSize + " players");
        }
        members.forEach(this::leave);
        Group group = new Group(id, members, kit, now);
        queues.computeIfAbsent(kit, ignored -> new ArrayList<>()).add(group);
        for (UUID member : members) {
            byPlayer.put(member, group);
        }
        return poll(kit);
    }

    /** Removes the whole group of a player. */
    public Optional<Group> leave(UUID player) {
        Group group = byPlayer.get(player);
        if (group == null) {
            return Optional.empty();
        }
        remove(group);
        return Optional.of(group);
    }

    public Optional<Group> groupOf(UUID player) {
        return Optional.ofNullable(byPlayer.get(player));
    }

    /** Players waiting for a kit. */
    public int waiting(String kit) {
        return queues.getOrDefault(kit, List.of()).stream().mapToInt(group -> group.members().size()).sum();
    }

    /** Players waiting in total. */
    public int waiting() {
        return byPlayer.size();
    }

    /** Every waiting group, oldest first per kit. */
    public List<Group> groups() {
        List<Group> all = new ArrayList<>();
        queues.values().forEach(all::addAll);
        return all;
    }

    /**
     * Forms two full teams from the longest-waiting groups of a kit, preferring the oldest groups.
     */
    public Optional<Match> poll(String kit) {
        List<Group> queue = queues.getOrDefault(kit, List.of());
        List<Group> window = queue.subList(0, Math.min(queue.size(), SEARCH_WINDOW));
        List<Group> first = new ArrayList<>();
        List<Group> second = new ArrayList<>();
        if (!fill(window, 0, first, 0, second, 0)) {
            return Optional.empty();
        }
        first.forEach(this::remove);
        second.forEach(this::remove);
        return Optional.of(new Match(List.copyOf(first), List.copyOf(second)));
    }

    /** Backtracking in queue order: each group goes to the first team, the second team, or waits. */
    private boolean fill(List<Group> groups, int index, List<Group> first, int firstSize, List<Group> second,
                         int secondSize) {
        if (firstSize == teamSize && secondSize == teamSize) {
            return true;
        }
        if (index >= groups.size()) {
            return false;
        }
        Group group = groups.get(index);
        int size = group.members().size();
        if (firstSize + size <= teamSize) {
            first.add(group);
            if (fill(groups, index + 1, first, firstSize + size, second, secondSize)) {
                return true;
            }
            first.removeLast();
        }
        if (secondSize + size <= teamSize && !(firstSize == 0 && secondSize == 0)) {
            second.add(group);
            if (fill(groups, index + 1, first, firstSize, second, secondSize + size)) {
                return true;
            }
            second.removeLast();
        }
        return fill(groups, index + 1, first, firstSize, second, secondSize);
    }

    private void remove(Group group) {
        List<Group> queue = queues.get(group.kit());
        if (queue != null) {
            queue.remove(group);
        }
        for (UUID member : group.members()) {
            byPlayer.remove(member, group);
        }
    }
}
