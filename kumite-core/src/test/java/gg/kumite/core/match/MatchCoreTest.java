package gg.kumite.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.core.match.MatchCore.Outcome;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatchCoreTest {

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private MatchCore duel(int bestOf) {
        return new MatchCore(List.of(List.of(alice), List.of(bob)), bestOf);
    }

    private static void fight(MatchCore match) {
        match.startCountdown();
        match.startFight();
    }

    @Test
    void runsThroughEveryStateOfASingleRound() {
        MatchCore match = duel(1);
        assertThat(match.state()).isEqualTo(MatchState.PREPARING);

        fight(match);
        assertThat(match.state()).isEqualTo(MatchState.FIGHTING);

        Outcome outcome = match.eliminate(bob);

        assertThat(outcome).isEqualTo(new Outcome.MatchOver(0, EndReason.VICTORY));
        assertThat(match.state()).isEqualTo(MatchState.ENDING);
        assertThat(match.winner()).hasValue(0);
        match.beginCleanup();
        match.finish();
        assertThat(match.state()).isEqualTo(MatchState.FINISHED);
    }

    @Test
    void bestOfThreeNeedsTwoRoundWins() {
        MatchCore match = duel(3);
        fight(match);

        assertThat(match.eliminate(bob)).isEqualTo(new Outcome.RoundWon(0, 1));
        assertThat(match.state()).isEqualTo(MatchState.PREPARING);
        assertThat(match.round()).isEqualTo(2);
        assertThat(match.isStanding(bob)).isTrue();

        fight(match);
        assertThat(match.eliminate(alice)).isEqualTo(new Outcome.RoundWon(1, 2));
        fight(match);
        assertThat(match.eliminate(alice)).isEqualTo(new Outcome.MatchOver(1, EndReason.VICTORY));
        assertThat(match.score(0)).isEqualTo(1);
        assertThat(match.score(1)).isEqualTo(2);
    }

    @Test
    void leavingIsAForfeitAtAnyTimeBeforeTheEnd() {
        MatchCore preparing = duel(1);
        assertThat(preparing.leave(alice)).isEqualTo(new Outcome.MatchOver(1, EndReason.FORFEIT));

        MatchCore countdown = duel(1);
        countdown.startCountdown();
        assertThat(countdown.leave(bob)).isEqualTo(new Outcome.MatchOver(0, EndReason.FORFEIT));

        MatchCore fighting = duel(3);
        fight(fighting);
        fighting.eliminate(bob);
        fight(fighting);
        assertThat(fighting.leave(alice)).isEqualTo(new Outcome.MatchOver(1, EndReason.FORFEIT));
    }

    @Test
    void leavingAfterTheResultChangesNothing() {
        MatchCore match = duel(1);
        fight(match);
        match.eliminate(bob);

        assertThat(match.leave(bob)).isInstanceOf(Outcome.Continue.class);
        assertThat(match.winner()).hasValue(0);
        assertThat(match.endReason()).isEqualTo(EndReason.VICTORY);
    }

    @Test
    void timeoutIsADrawAndAbortHasNoResult() {
        MatchCore timedOut = duel(1);
        fight(timedOut);
        Outcome draw = timedOut.timeout();
        assertThat(draw).isEqualTo(new Outcome.MatchOver(-1, EndReason.TIMEOUT));
        assertThat(((Outcome.MatchOver) draw).isDraw()).isTrue();
        assertThat(timedOut.winner()).isEmpty();

        MatchCore aborted = duel(1);
        aborted.startCountdown();
        assertThat(aborted.abort()).isEqualTo(new Outcome.MatchOver(-1, EndReason.ABORTED));
        assertThat(aborted.abort()).isInstanceOf(Outcome.Continue.class);
    }

    @Test
    void teamsNeedEveryMemberDown() {
        UUID carol = UUID.randomUUID();
        UUID dave = UUID.randomUUID();
        MatchCore match = new MatchCore(List.of(List.of(alice, carol), List.of(bob, dave)), 1);
        fight(match);

        assertThat(match.eliminate(bob)).isInstanceOf(Outcome.Continue.class);
        assertThat(match.eliminate(alice)).isInstanceOf(Outcome.Continue.class);
        assertThat(match.eliminate(dave)).isEqualTo(new Outcome.MatchOver(0, EndReason.VICTORY));
    }

    @Test
    void eliminationsAfterTheDecisionAreIgnored() {
        MatchCore match = duel(1);
        fight(match);

        match.eliminate(bob);
        // Alice died in the same explosion a moment later.
        assertThat(match.eliminate(alice)).isInstanceOf(Outcome.Continue.class);
        assertThat(match.winner()).hasValue(0);
    }

    @Test
    void aLeaverInAThreeWayMatchLeavesTheOthersFighting() {
        UUID carol = UUID.randomUUID();
        MatchCore match = new MatchCore(List.of(List.of(alice), List.of(bob), List.of(carol)), 1);
        fight(match);

        match.eliminate(alice);
        assertThat(match.leave(carol)).isEqualTo(new Outcome.MatchOver(1, EndReason.VICTORY));
    }

    @Test
    void rejectsInvalidSetupsAndTransitions() {
        assertThatThrownBy(() -> new MatchCore(List.of(List.of(alice)), 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchCore(List.of(List.of(alice), List.of(alice)), 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> duel(2)).isInstanceOf(IllegalArgumentException.class);

        MatchCore match = duel(1);
        assertThat(match.eliminate(alice)).isInstanceOf(Outcome.Continue.class);
        assertThatThrownBy(match::startFight).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> match.leave(UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eliminatingTwiceCountsOnce() {
        MatchCore match = duel(3);
        fight(match);
        match.eliminate(bob);
        fight(match);

        assertThat(match.score(0)).isEqualTo(1);
        assertThat(match.teamOf(bob)).isEqualTo(1);
        assertThat(match.teamOf(UUID.randomUUID())).isEqualTo(-1);
    }
}
