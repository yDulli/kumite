package gg.kumite.core.queue;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RankedQueueTest {

    private static final RankedQueue.PairFilter ANYONE = (a, b) -> true;
    private final RankedQueue queue = new RankedQueue(new SearchWindow(100, 50, 5_000, 400));

    @Test
    void theWindowWidensWithTheWaitingTime() {
        SearchWindow window = new SearchWindow(100, 50, 5_000, 400);

        assertThat(window.range(0)).isEqualTo(100);
        assertThat(window.range(4_999)).isEqualTo(100);
        assertThat(window.range(5_000)).isEqualTo(150);
        assertThat(window.range(60_000)).isEqualTo(400);
    }

    @Test
    void closeRatingsArePairedRightAway() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        queue.join(a, "nodebuff", 1500, 0);
        queue.join(b, "nodebuff", 1580, 1_000);

        List<RankedQueue.Pair> pairs = queue.match(1_000, ANYONE);

        assertThat(pairs).hasSize(1);
        assertThat(pairs.getFirst().first().player()).isEqualTo(a);
        assertThat(queue.contains(a) || queue.contains(b)).isFalse();
    }

    @Test
    void distantRatingsWaitUntilBothWindowsAreWideEnough() {
        UUID low = UUID.randomUUID();
        UUID high = UUID.randomUUID();
        queue.join(low, "sumo", 1400, 0);
        queue.join(high, "sumo", 1620, 10_000);

        // low accepts 200 after 10 s, but high only 100.
        assertThat(queue.match(10_000, ANYONE)).isEmpty();
        // 20 s: low 300, high 150 – still not.
        assertThat(queue.match(20_000, ANYONE)).isEmpty();
        // 25 s: high waited 15 s → 250 ≥ 220.
        assertThat(queue.match(25_000, ANYONE)).hasSize(1);
    }

    @Test
    void kitsAreSeparate() {
        queue.join(UUID.randomUUID(), "sumo", 1500, 0);
        queue.join(UUID.randomUUID(), "gapple", 1500, 0);

        assertThat(queue.match(0, ANYONE)).isEmpty();
        assertThat(queue.size("sumo")).isEqualTo(1);
    }

    @Test
    void theLongestWaitingPlayerGetsTheClosestOpponent() {
        UUID first = UUID.randomUUID();
        UUID far = UUID.randomUUID();
        UUID close = UUID.randomUUID();
        UUID last = UUID.randomUUID();
        queue.join(first, "nodebuff", 1500, 0);
        queue.join(far, "nodebuff", 1590, 1);
        queue.join(close, "nodebuff", 1510, 2);
        queue.join(last, "nodebuff", 1600, 3);

        List<RankedQueue.Pair> pairs = queue.match(3, ANYONE);

        assertThat(pairs).extracting(pair -> pair.first().player() + ">" + pair.second().player())
                .containsExactly(first + ">" + close, far + ">" + last);
    }

    @Test
    void theFilterBlocksPairs() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        queue.join(a, "nodebuff", 1500, 0);
        queue.join(b, "nodebuff", 1500, 1);

        assertThat(queue.match(1, (x, y) -> false)).isEmpty();
        queue.join(c, "nodebuff", 1550, 2);
        List<RankedQueue.Pair> pairs = queue.match(2, (x, y) -> !(x.equals(a) && y.equals(b) || x.equals(b) && y.equals(a)));
        assertThat(pairs).hasSize(1);
        assertThat(pairs.getFirst().second().player()).isEqualTo(c);
        assertThat(queue.contains(b)).isTrue();
    }

    @Test
    void uncertainPlayersSearchWider() {
        UUID fresh = UUID.randomUUID();
        UUID veteran = UUID.randomUUID();
        // 300 apart: the fresh player accepts 100 + 240, the veteran 100 + 250 – both cover it at once.
        queue.join(fresh, "sumo", 1650, 240, 0);
        queue.join(veteran, "sumo", 1350, 250, 0);

        assertThat(queue.match(0, ANYONE)).hasSize(1);

        queue.join(fresh, "sumo", 1650, 240, 0);
        queue.join(veteran, "sumo", 1350, 0, 0);
        // The veteran's own range (100) still has to cover the difference.
        assertThat(queue.match(0, ANYONE)).isEmpty();
    }

    @Test
    void joiningTwiceAndLeaving() {
        UUID a = UUID.randomUUID();

        assertThat(queue.join(a, "sumo", 1500, 0)).isTrue();
        assertThat(queue.join(a, "nodebuff", 1500, 0)).isFalse();
        assertThat(queue.entry(a)).get().extracting(RankedQueue.Entry::kit).isEqualTo("sumo");
        assertThat(queue.leave(a)).isTrue();
        assertThat(queue.leave(a)).isFalse();
    }
}
