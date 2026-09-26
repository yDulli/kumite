package gg.kumite.core.party;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * All parties. A player is in at most one party; invites expire. Pure logic without any platform code – the caller
 * sends the messages and keeps it on one thread.
 */
public final class Parties {

    /** Result of {@link #invite}. */
    public enum InviteResult {
        INVITED,
        /** The target is already a member of this party. */
        ALREADY_MEMBER,
        /** The target is in another party. */
        IN_OTHER_PARTY,
        FULL
    }

    /** Result of {@link #accept}. */
    public enum JoinResult {
        JOINED,
        NO_INVITE,
        ALREADY_IN_PARTY,
        FULL
    }

    /**
     * What happened when a player left or was removed.
     *
     * @param party     the party the player was in
     * @param newLeader the new leader if the leader left, otherwise {@code null}
     * @param disbanded whether the party is gone (nobody left)
     */
    public record Left(Party party, UUID newLeader, boolean disbanded) {
    }

    /**
     * An invite that ran out.
     *
     * @param party   the inviting party
     * @param invitee the invited player
     */
    public record Expired(Party party, UUID invitee) {
    }

    private final Map<UUID, Party> parties = new LinkedHashMap<>();
    private final Map<UUID, Party> byMember = new LinkedHashMap<>();

    /**
     * Creates a party with the player as leader.
     *
     * @throws IllegalStateException if the player is already in a party
     */
    public Party create(UUID leader, int maxSize) {
        if (byMember.containsKey(leader)) {
            throw new IllegalStateException(leader + " is already in a party");
        }
        Party party = new Party(UUID.randomUUID(), leader, Math.max(2, maxSize));
        parties.put(party.id(), party);
        byMember.put(leader, party);
        return party;
    }

    public Optional<Party> partyOf(UUID player) {
        return Optional.ofNullable(byMember.get(player));
    }

    public Collection<Party> all() {
        return List.copyOf(parties.values());
    }

    public InviteResult invite(Party party, UUID target, long expiresAt) {
        Party current = byMember.get(target);
        if (current == party) {
            return InviteResult.ALREADY_MEMBER;
        }
        if (current != null) {
            return InviteResult.IN_OTHER_PARTY;
        }
        if (party.isFull()) {
            return InviteResult.FULL;
        }
        party.invite(target, expiresAt);
        return InviteResult.INVITED;
    }

    /** The parties that invited the player and whose invites are still valid, oldest first. */
    public List<Party> invitesFor(UUID player, long now) {
        List<Party> result = new ArrayList<>();
        for (Party party : parties.values()) {
            if (party.isInvited(player, now)) {
                result.add(party);
            }
        }
        return result;
    }

    /** The player accepts the invite of a party. */
    public JoinResult accept(UUID player, Party party, long now) {
        if (byMember.containsKey(player)) {
            return JoinResult.ALREADY_IN_PARTY;
        }
        if (!parties.containsKey(party.id()) || !party.isInvited(player, now)) {
            return JoinResult.NO_INVITE;
        }
        if (party.isFull()) {
            return JoinResult.FULL;
        }
        party.add(player);
        byMember.put(player, party);
        // One party is enough: other invites of this player are dropped.
        for (Party other : parties.values()) {
            other.removeInvite(player);
        }
        return JoinResult.JOINED;
    }

    /** The player declines the invite of a party. */
    public boolean deny(UUID player, Party party) {
        return party.removeInvite(player);
    }

    /** The player leaves their party (also used for kicks and quits). */
    public Optional<Left> leave(UUID player) {
        Party party = byMember.remove(player);
        if (party == null) {
            return Optional.empty();
        }
        UUID newLeader = party.remove(player);
        boolean disbanded = party.size() == 0;
        if (disbanded) {
            parties.remove(party.id());
        }
        return Optional.of(new Left(party, newLeader, disbanded));
    }

    /**
     * Dissolves a party.
     *
     * @return the former members
     */
    public List<UUID> disband(Party party) {
        List<UUID> members = List.copyOf(party.members());
        for (UUID member : members) {
            byMember.remove(member);
        }
        parties.remove(party.id());
        return members;
    }

    /** Makes a member the leader. */
    public boolean promote(Party party, UUID member) {
        if (!party.isMember(member) || party.isLeader(member)) {
            return false;
        }
        party.promote(member);
        return true;
    }

    /** Removes every invite that ran out. */
    public List<Expired> expireInvites(long now) {
        List<Expired> expired = new ArrayList<>();
        for (Party party : parties.values()) {
            for (UUID invitee : party.expireInvites(now)) {
                expired.add(new Expired(party, invitee));
            }
        }
        return expired;
    }
}
