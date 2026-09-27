package gg.kumite.core.clan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClanTest {

    private final UUID leader = UUID.randomUUID();
    private final UUID officer = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    private Clan clan() {
        return Clan.found(1, "KMT", "Kumite", new ClanMember(leader, "Leader", ClanRole.MEMBER, 100))
                .withMember(new ClanMember(member, "member", ClanRole.MEMBER, 300))
                .withMember(new ClanMember(officer, "Officer", ClanRole.OFFICER, 200));
    }

    @Test
    void membersAreListedByRoleThenAge() {
        assertThat(clan().memberList()).extracting(ClanMember::name).containsExactly("Leader", "Officer", "member");
        assertThat(clan().leader().player()).isEqualTo(leader);
        assertThat(clan().record()).isEqualTo(ClanRecord.NEW);
    }

    @Test
    void handingOverTheLeadKeepsExactlyOneLeader() {
        Clan changed = clan().withLeader(member);
        assertThat(changed.leader().player()).isEqualTo(member);
        assertThat(changed.member(leader).orElseThrow().role()).isEqualTo(ClanRole.OFFICER);
        assertThatThrownBy(() -> clan().withRole(member, ClanRole.LEADER)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clan().withRole(leader, ClanRole.MEMBER)).isInstanceOf(IllegalArgumentException.class);
        assertThat(clan().withRole(officer, ClanRole.MEMBER).member(officer).orElseThrow().role()).isEqualTo(ClanRole.MEMBER);
        assertThat(clan().without(member).size()).isEqualTo(2);
        assertThat(clan().withColor(ClanColor.GOLD).withLeader(member).color()).isEqualTo(ClanColor.GOLD);
        assertThat(ClanColor.byId("Light_Purple")).contains(ClanColor.LIGHT_PURPLE);
        assertThat(ClanColor.byId("black")).isEmpty();
    }

    @Test
    void rolesDecideWhatSomeoneMayDo() {
        assertThat(ClanRole.OFFICER.canKick(ClanRole.MEMBER)).isTrue();
        assertThat(ClanRole.OFFICER.canKick(ClanRole.OFFICER)).isFalse();
        assertThat(ClanRole.LEADER.canKick(ClanRole.OFFICER)).isTrue();
        assertThat(ClanRole.MEMBER.canKick(ClanRole.MEMBER)).isFalse();
        assertThat(ClanRole.MEMBER.canInvite()).isFalse();
        assertThat(ClanRole.OFFICER.canManageWars()).isTrue();
        assertThat(ClanRole.OFFICER.canManageRoles()).isFalse();
        assertThat(ClanRole.byId("Officer")).contains(ClanRole.OFFICER);
    }

    @Test
    void tagsAndNamesFollowTheRules() {
        assertThat(ClanNames.checkTag("KMT")).isEmpty();
        assertThat(ClanNames.checkTag("K")).contains(ClanNames.Problem.TAG_LENGTH);
        assertThat(ClanNames.checkTag("TOOLONG")).contains(ClanNames.Problem.TAG_LENGTH);
        assertThat(ClanNames.checkTag("K-T")).contains(ClanNames.Problem.TAG_CHARACTERS);
        assertThat(ClanNames.checkTag("JOIN")).contains(ClanNames.Problem.TAG_RESERVED);
        assertThat(ClanNames.checkTag("deny")).contains(ClanNames.Problem.TAG_RESERVED);
        assertThat(ClanNames.checkName("Kumite Bots")).isEmpty();
        assertThat(ClanNames.checkName("The_Best-Clan 2")).isEmpty();
        assertThat(ClanNames.checkName("ab")).contains(ClanNames.Problem.NAME_LENGTH);
        assertThat(ClanNames.checkName(" Kumite")).contains(ClanNames.Problem.NAME_CHARACTERS);
        assertThat(ClanNames.checkName("Kumite  Bots")).contains(ClanNames.Problem.NAME_CHARACTERS);
        assertThat(ClanNames.checkName("<red>Evil")).contains(ClanNames.Problem.NAME_CHARACTERS);
        assertThat(ClanNames.key("KmT")).isEqualTo(ClanNames.key("kmt"));
    }

    @Test
    void warsAreCountedAndRated() {
        ClanWarTally.Result result = ClanWarTally.count(List.of(ClanWarTally.Duel.FIRST, ClanWarTally.Duel.DRAW,
                ClanWarTally.Duel.SECOND, ClanWarTally.Duel.FIRST));
        assertThat(result).isEqualTo(new ClanWarTally.Result(2, 1, ClanWarTally.Outcome.FIRST));
        assertThat(ClanWarTally.count(List.of()).outcome()).isEqualTo(ClanWarTally.Outcome.DRAW);

        double[] even = ClanWarRating.update(1000, 1000, result.scoreOfFirst(), 32);
        assertThat(even[0]).isCloseTo(1016, within(1e-9));
        assertThat(even[1]).isCloseTo(984, within(1e-9));
        // An upset moves more than an expected win.
        double upset = ClanWarRating.update(1000, 1200, 1, 32)[0] - 1000;
        double expected = ClanWarRating.update(1200, 1000, 1, 32)[0] - 1200;
        assertThat(upset).isGreaterThan(expected);
        assertThat(ClanWarRating.update(1100, 1000, 0.5, 32)[0]).isLessThan(1100);

        ClanRecord after = ClanRecord.NEW.after(even[0], ClanWarTally.Outcome.FIRST, true);
        assertThat(after).isEqualTo(new ClanRecord(1016, 1, 1, 0, 0));
        assertThat(ClanRecord.NEW.after(984, ClanWarTally.Outcome.FIRST, false).losses()).isEqualTo(1);
        assertThat(after.displayRating()).isEqualTo(1016);
    }
}
