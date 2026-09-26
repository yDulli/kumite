package gg.kumite.core.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TeamQueueTest {

    private final TeamQueue queue = new TeamQueue(2);

    private static UUID id() {
        return UUID.randomUUID();
    }

    @Test
    void fourSinglePlayersMakeTwoTeams() {
        UUID a = id();
        UUID b = id();
        UUID c = id();
        UUID d = id();
        assertThat(queue.join(a, List.of(a), "sumo", 1)).isEmpty();
        assertThat(queue.join(b, List.of(b), "sumo", 2)).isEmpty();
        assertThat(queue.join(c, List.of(c), "sumo", 3)).isEmpty();

        TeamQueue.Match match = queue.join(d, List.of(d), "sumo", 4).orElseThrow();

        assertThat(match.firstPlayers()).containsExactly(a, b);
        assertThat(match.secondPlayers()).containsExactly(c, d);
        assertThat(queue.waiting()).isZero();
    }

    @Test
    void aDuoPlaysTwoSinglePlayersAndIsNeverSplit() {
        UUID solo1 = id();
        UUID solo2 = id();
        UUID solo3 = id();
        UUID duoA = id();
        UUID duoB = id();
        queue.join(solo1, List.of(solo1), "sumo", 1);
        queue.join(solo2, List.of(solo2), "sumo", 2);
        queue.join(solo3, List.of(solo3), "sumo", 3);

        // A greedy fill would put solo3 into the second team and leave no room for the duo.
        TeamQueue.Match match = queue.join(id(), List.of(duoA, duoB), "sumo", 4).orElseThrow();

        assertThat(match.firstPlayers()).containsExactly(solo1, solo2);
        assertThat(match.secondPlayers()).containsExactly(duoA, duoB);
        assertThat(queue.groupOf(solo3)).isPresent();
    }

    @Test
    void twoDuosPlayEachOther() {
        UUID party1 = id();
        UUID party2 = id();
        List<UUID> first = List.of(id(), id());
        List<UUID> second = List.of(id(), id());
        queue.join(party1, first, "classic", 1);

        TeamQueue.Match match = queue.join(party2, second, "classic", 2).orElseThrow();

        assertThat(match.first()).extracting(TeamQueue.Group::id).containsExactly(party1);
        assertThat(match.second()).extracting(TeamQueue.Group::id).containsExactly(party2);
    }

    @Test
    void kitsAreSeparate() {
        for (int i = 0; i < 3; i++) {
            UUID player = id();
            queue.join(player, List.of(player), "sumo", i);
        }
        UUID other = id();

        assertThat(queue.join(other, List.of(other), "classic", 5)).isEmpty();
        assertThat(queue.waiting("sumo")).isEqualTo(3);
        assertThat(queue.waiting("classic")).isEqualTo(1);
    }

    @Test
    void leavingRemovesTheWholeGroup() {
        UUID a = id();
        UUID b = id();
        queue.join(id(), List.of(a, b), "sumo", 1);

        Optional<TeamQueue.Group> left = queue.leave(b);

        assertThat(left).isPresent();
        assertThat(queue.groupOf(a)).isEmpty();
        assertThat(queue.waiting()).isZero();
    }

    @Test
    void joiningAgainReplacesTheOldEntry() {
        UUID a = id();
        queue.join(a, List.of(a), "sumo", 1);
        queue.join(a, List.of(a), "classic", 2);

        assertThat(queue.waiting("sumo")).isZero();
        assertThat(queue.waiting("classic")).isEqualTo(1);
    }

    @Test
    void groupsBiggerThanATeamAreRefused() {
        assertThatThrownBy(() -> queue.join(id(), List.of(id(), id(), id()), "sumo", 1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
