package gg.kumite.core.party;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A group of players who play together: one leader, members in the order they joined, open invites with an expiry.
 * Changed only through {@link Parties}, which keeps "one party per player" true.
 */
public final class Party {

    private final UUID id;
    private final int maxSize;
    private final List<UUID> members = new ArrayList<>();
    private final Map<UUID, Long> invites = new LinkedHashMap<>();
    private UUID leader;

    Party(UUID id, UUID leader, int maxSize) {
        this.id = id;
        this.leader = leader;
        this.maxSize = maxSize;
        members.add(leader);
    }

    public UUID id() {
        return id;
    }

    public UUID leader() {
        return leader;
    }

    /** All members, the leader included, in the order they joined. */
    public List<UUID> members() {
        return Collections.unmodifiableList(members);
    }

    public int size() {
        return members.size();
    }

    public int maxSize() {
        return maxSize;
    }

    public boolean isFull() {
        return members.size() >= maxSize;
    }

    public boolean isMember(UUID player) {
        return members.contains(player);
    }

    public boolean isLeader(UUID player) {
        return leader.equals(player);
    }

    /** Whether the player has an invite that is still valid. */
    public boolean isInvited(UUID player, long now) {
        Long expiresAt = invites.get(player);
        return expiresAt != null && expiresAt > now;
    }

    /** Players with an open invite. */
    public List<UUID> invited() {
        return List.copyOf(invites.keySet());
    }

    void invite(UUID player, long expiresAt) {
        invites.put(player, expiresAt);
    }

    boolean removeInvite(UUID player) {
        return invites.remove(player) != null;
    }

    /** Removes expired invites. */
    List<UUID> expireInvites(long now) {
        List<UUID> expired = new ArrayList<>();
        invites.entrySet().removeIf(entry -> {
            if (entry.getValue() <= now) {
                expired.add(entry.getKey());
                return true;
            }
            return false;
        });
        return expired;
    }

    void add(UUID player) {
        invites.remove(player);
        members.add(player);
    }

    /**
     * Removes a member. If it was the leader, the member who joined earliest takes over.
     *
     * @return the new leader, or {@code null} if the leader did not change
     */
    UUID remove(UUID player) {
        members.remove(player);
        if (!leader.equals(player) || members.isEmpty()) {
            return null;
        }
        leader = members.getFirst();
        return leader;
    }

    void promote(UUID player) {
        leader = player;
    }
}
