package gg.kumite.core.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OpponentHistoryTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID C = UUID.randomUUID();
    private static final long HOUR = 3_600_000L;

    private final OpponentHistory history = new OpponentHistory(24 * HOUR, List.of(1.0, 0.75, 0.5, 0.25));

    @Test
    void repeatedOpponentsGiveLessRating() {
        assertThat(history.factor(A, B, 0)).isEqualTo(1.0);
        history.record(A, B, 0);
        assertThat(history.factor(B, A, HOUR)).isEqualTo(0.75);
        history.record(B, A, HOUR);
        history.record(A, B, 2 * HOUR);
        history.record(A, B, 3 * HOUR);
        history.record(A, B, 4 * HOUR);
        assertThat(history.factor(A, B, 5 * HOUR)).isEqualTo(0.25);
        assertThat(history.factor(A, C, 5 * HOUR)).isEqualTo(1.0);
    }

    @Test
    void oldGamesStopCounting() {
        history.record(A, B, 0);
        history.record(A, B, 20 * HOUR);

        assertThat(history.recentGames(A, B, 25 * HOUR)).isEqualTo(1);
        history.prune(50 * HOUR);
        assertThat(history.pairs()).isZero();
        assertThat(history.factor(A, B, 50 * HOUR)).isEqualTo(1.0);
    }

    @Test
    void rematchCooldownLooksAtTheLastGame() {
        history.record(A, B, 0);
        history.record(A, B, 10 * 60_000L);

        assertThat(history.playedWithin(A, B, 11 * 60_000L, 2 * 60_000L)).isTrue();
        assertThat(history.playedWithin(B, A, 13 * 60_000L, 2 * 60_000L)).isFalse();
        assertThat(history.playedWithin(A, C, 0, 2 * 60_000L)).isFalse();
    }

    @Test
    void rejectsInvalidFactors() {
        assertThatThrownBy(() -> new OpponentHistory(HOUR, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OpponentHistory(HOUR, List.of(1.2))).isInstanceOf(IllegalArgumentException.class);
    }
}
