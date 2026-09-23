package gg.kumite.core.queue;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class UnrankedQueueTest {

    private final UnrankedQueue queue = new UnrankedQueue();
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private final UUID c = UUID.randomUUID();

    @Test
    void pairsTheTwoLongestWaitingPlayersOfAKit() {
        assertThat(queue.join(a, "nodebuff", 1)).isEmpty();
        assertThat(queue.join(b, "sumo", 2)).isEmpty();

        UnrankedQueue.Pair pair = queue.join(c, "nodebuff", 3).orElseThrow();

        assertThat(pair.first().player()).isEqualTo(a);
        assertThat(pair.second().player()).isEqualTo(c);
        assertThat(queue.contains(a)).isFalse();
        assertThat(queue.contains(b)).isTrue();
        assertThat(queue.size("nodebuff")).isZero();
        assertThat(queue.size("sumo")).isEqualTo(1);
    }

    @Test
    void joiningAnotherKitSwitchesTheQueue() {
        queue.join(a, "nodebuff", 1);
        queue.join(a, "sumo", 2);

        assertThat(queue.size("nodebuff")).isZero();
        assertThat(queue.entry(a)).hasValueSatisfying(entry -> assertThat(entry.kit()).isEqualTo("sumo"));
        assertThat(queue.join(b, "nodebuff", 3)).isEmpty();
    }

    @Test
    void leavingRemovesThePlayer() {
        queue.join(a, "nodebuff", 1);

        assertThat(queue.leave(a)).isTrue();
        assertThat(queue.leave(a)).isFalse();
        assertThat(queue.join(b, "nodebuff", 2)).isEmpty();
    }

    @Test
    void requeuedPlayersGoFirstAndKeepTheirWaitingTime() {
        UnrankedQueue.Pair pair = queue.join(a, "nodebuff", 1).or(() -> queue.join(b, "nodebuff", 2)).orElseThrow();
        queue.join(c, "nodebuff", 3);

        queue.requeue(pair.first());
        queue.requeue(pair.second());

        assertThat(queue.kitsReadyToPair()).containsExactly("nodebuff");
        UnrankedQueue.Pair next = queue.poll("nodebuff").orElseThrow();
        assertThat(next.first().player()).isEqualTo(b);
        assertThat(next.second().player()).isEqualTo(a);
        assertThat(next.second().joinedAt()).isEqualTo(1);
        assertThat(queue.entry(c)).isPresent();
    }

    @Test
    void requeueDoesNothingIfThePlayerAlreadyJoinedAgain() {
        UnrankedQueue.Pair pair = queue.join(a, "nodebuff", 1).or(() -> queue.join(b, "nodebuff", 2)).orElseThrow();
        queue.join(a, "sumo", 5);

        queue.requeue(pair.first());

        assertThat(queue.entry(a)).hasValueSatisfying(entry -> assertThat(entry.kit()).isEqualTo("sumo"));
    }
}
