package gg.kumite.core.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PartiesTest {

    private final Parties parties = new Parties();
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID carol = UUID.randomUUID();
    private final UUID dave = UUID.randomUUID();

    @Test
    void invitedPlayersJoinAndOtherInvitesAreDropped() {
        Party first = parties.create(alice, 8);
        Party second = parties.create(dave, 8);
        assertThat(parties.invite(first, bob, 1_000)).isEqualTo(Parties.InviteResult.INVITED);
        assertThat(parties.invite(second, bob, 1_000)).isEqualTo(Parties.InviteResult.INVITED);
        assertThat(parties.invitesFor(bob, 0)).containsExactly(first, second);

        assertThat(parties.accept(bob, first, 500)).isEqualTo(Parties.JoinResult.JOINED);

        assertThat(first.members()).containsExactly(alice, bob);
        assertThat(parties.partyOf(bob)).contains(first);
        assertThat(parties.invitesFor(bob, 0)).isEmpty();
        assertThat(parties.accept(bob, second, 500)).isEqualTo(Parties.JoinResult.ALREADY_IN_PARTY);
    }

    @Test
    void invitesExpire() {
        Party party = parties.create(alice, 8);
        parties.invite(party, bob, 1_000);

        assertThat(parties.expireInvites(999)).isEmpty();
        assertThat(parties.expireInvites(1_000)).containsExactly(new Parties.Expired(party, bob));
        assertThat(parties.accept(bob, party, 1_001)).isEqualTo(Parties.JoinResult.NO_INVITE);
    }

    @Test
    void membersOfOtherPartiesAndFullPartiesCantBeInvited() {
        Party party = parties.create(alice, 2);
        parties.create(carol, 8);
        parties.invite(party, bob, 1_000);
        parties.accept(bob, party, 0);

        assertThat(parties.invite(party, bob, 1_000)).isEqualTo(Parties.InviteResult.ALREADY_MEMBER);
        assertThat(parties.invite(party, carol, 1_000)).isEqualTo(Parties.InviteResult.IN_OTHER_PARTY);
        assertThat(parties.invite(party, dave, 1_000)).isEqualTo(Parties.InviteResult.FULL);
        assertThatThrownBy(() -> parties.create(bob, 8)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theOldestMemberLeadsWhenTheLeaderLeaves() {
        Party party = partyOf(alice, bob, carol);

        Parties.Left left = parties.leave(alice).orElseThrow();

        assertThat(left.newLeader()).isEqualTo(bob);
        assertThat(left.disbanded()).isFalse();
        assertThat(party.leader()).isEqualTo(bob);
        assertThat(party.members()).containsExactly(bob, carol);
        assertThat(parties.partyOf(alice)).isEmpty();
    }

    @Test
    void thePartyIsGoneWhenTheLastMemberLeaves() {
        Party party = parties.create(alice, 8);

        Parties.Left left = parties.leave(alice).orElseThrow();

        assertThat(left.disbanded()).isTrue();
        assertThat(parties.all()).isEmpty();
        assertThat(parties.accept(bob, party, 0)).isEqualTo(Parties.JoinResult.NO_INVITE);
    }

    @Test
    void disbandingFreesEveryMember() {
        Party party = partyOf(alice, bob, carol);

        assertThat(parties.disband(party)).containsExactly(alice, bob, carol);
        assertThat(parties.partyOf(bob)).isEmpty();
        assertThat(parties.all()).isEmpty();
    }

    @Test
    void promotingHandsOverTheLead() {
        Party party = partyOf(alice, bob);

        assertThat(parties.promote(party, bob)).isTrue();
        assertThat(party.isLeader(bob)).isTrue();
        assertThat(parties.promote(party, carol)).isFalse();
    }

    @Test
    void splitsIntoTwoEvenTeamsAndFreeForAll() {
        List<UUID> members = List.of(alice, bob, carol, dave, UUID.randomUUID());

        List<List<UUID>> teams = TeamSplit.split(members, new Random(7));

        assertThat(teams).hasSize(2);
        assertThat(teams.get(0)).hasSize(3);
        assertThat(teams.get(1)).hasSize(2);
        assertThat(teams.stream().flatMap(List::stream).toList()).containsExactlyInAnyOrderElementsOf(members);
        assertThat(TeamSplit.freeForAll(List.of(alice, bob, carol))).containsExactly(List.of(alice), List.of(bob),
                List.of(carol));
        assertThatThrownBy(() -> TeamSplit.split(List.of(alice), new Random())).isInstanceOf(IllegalArgumentException.class);
    }

    private Party partyOf(UUID leader, UUID... members) {
        Party party = parties.create(leader, 8);
        for (UUID member : members) {
            parties.invite(party, member, Long.MAX_VALUE);
            parties.accept(member, party, 0);
        }
        return party;
    }
}
