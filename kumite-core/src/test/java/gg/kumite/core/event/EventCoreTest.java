package gg.kumite.core.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EventCoreTest {

    private static List<Bracket.Entrant> entrants(int count) {
        List<Bracket.Entrant> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(new Bracket.Entrant(UUID.randomUUID(), "P" + i));
        }
        return list;
    }

    @Test
    void seedsLikeARealBracket() {
        assertThat(Bracket.seedOrder(8)).containsExactly(1, 8, 4, 5, 2, 7, 3, 6);
        Bracket bracket = Bracket.seed(entrants(8));
        assertThat(bracket.rounds()).hasSize(3);
        assertThat(bracket.rounds().getFirst()).extracting(match -> match.first().name() + "-" + match.second().name())
                .containsExactly("P1-P8", "P4-P5", "P2-P7", "P3-P6");
        assertThat(bracket.playable()).hasSize(4);
    }

    @Test
    void theBestSeedsGetTheByes() {
        Bracket bracket = Bracket.seed(entrants(6));
        List<Bracket.Match> first = bracket.rounds().getFirst();
        assertThat(first.get(0).bye()).isTrue();
        assertThat(first.get(0).winner().name()).isEqualTo("P1");
        assertThat(first.get(2).bye()).isTrue();
        assertThat(first.get(2).winner().name()).isEqualTo("P2");
        // P1 already waits in the semi-final; the others fight first.
        assertThat(bracket.rounds().get(1).get(0).first().name()).isEqualTo("P1");
        assertThat(bracket.playable()).extracting(match -> match.first().name()).containsExactly("P4", "P3");
    }

    @Test
    void winnersMoveOnToTheChampion() {
        List<Bracket.Entrant> players = entrants(5);
        Bracket bracket = Bracket.seed(players);
        // Every match goes to the better seed (lower number).
        while (bracket.champion().isEmpty()) {
            Bracket.Match match = bracket.playable().getFirst();
            Bracket.Entrant better = Integer.parseInt(match.first().name().substring(1))
                    < Integer.parseInt(match.second().name().substring(1)) ? match.first() : match.second();
            bracket.result(match, better.player());
        }
        assertThat(bracket.champion()).contains(players.getFirst());
        assertThat(bracket.roundsLeft(bracket.rounds().getLast().getFirst())).isZero();
        assertThat(bracket.openMatchOf(players.get(4).player())).isEmpty();
        assertThatThrownBy(() -> Bracket.seed(entrants(1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theHillScoresOnlyForOneHolder() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        KingOfTheHill hill = new KingOfTheHill(3);
        assertThat(hill.second(Set.of(a))).isEmpty();
        assertThat(hill.second(Set.of(a, b))).isEmpty();
        assertThat(hill.second(Set.of())).isEmpty();
        assertThat(hill.second(Set.of(b))).isEmpty();
        assertThat(hill.second(Set.of(a))).isEmpty();
        assertThat(hill.points(a)).isEqualTo(2);
        assertThat(hill.second(Set.of(a))).contains(a);
        assertThat(hill.points()).containsEntry(b, 1);
    }
}
