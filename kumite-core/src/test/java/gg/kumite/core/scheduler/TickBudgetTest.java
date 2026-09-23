package gg.kumite.core.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.arena.SlotGrid;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class TickBudgetTest {

    private long now;
    private final TickBudget budget = new TickBudget(() -> now);

    /** A job of {@code units} work units that each take {@code nanosPerUnit}. */
    private TickBudget.Job job(int units, long nanosPerUnit, AtomicInteger done) {
        return deadline -> {
            while (done.get() < units) {
                now += nanosPerUnit;
                done.incrementAndGet();
                if (deadline.passed()) {
                    return done.get() >= units;
                }
            }
            return true;
        };
    }

    @Test
    void spreadsAJobOverTicksWithinTheBudget() {
        AtomicInteger progress = new AtomicInteger();
        CompletableFuture<TickBudget.Stats> result = budget.submit("paste", job(1000, 10_000, progress));

        int ticks = 0;
        while (!result.isDone()) {
            budget.tick(3_000_000);
            ticks++;
            assertThat(budget.lastTickNanos()).isLessThanOrEqualTo(3_000_000 + 10_000);
        }

        TickBudget.Stats stats = result.join();
        assertThat(ticks).isEqualTo(4); // 10 ms of work in 3 ms slices
        assertThat(stats.ticks()).isEqualTo(4);
        assertThat(stats.workNanos()).isEqualTo(10_000_000);
        assertThat(stats.maxTickNanos()).isLessThanOrEqualTo(3_010_000);
    }

    @Test
    void runsJobsInOrderAndHandsOverRemainingBudget() {
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        CompletableFuture<TickBudget.Stats> first = budget.submit("a", job(100, 10_000, a)); // 1 ms
        CompletableFuture<TickBudget.Stats> second = budget.submit("b", job(100, 10_000, b)); // 1 ms

        budget.tick(3_000_000);

        assertThat(first).isCompleted();
        assertThat(second).isCompleted();
        assertThat(budget.pending()).isZero();
    }

    @Test
    void waitingJobsDoNotBlockOthersOrSpinForever() {
        AtomicInteger calls = new AtomicInteger();
        budget.submit("waiting", deadline -> {
            calls.incrementAndGet();
            return false; // e.g. chunks are still loading
        });
        AtomicInteger other = new AtomicInteger();
        CompletableFuture<TickBudget.Stats> next = budget.submit("other", job(10, 1_000, other));

        budget.tick(3_000_000);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(next).isCompleted();
        assertThat(budget.pending()).isEqualTo(1);
    }

    @Test
    void failingJobsCompleteExceptionallyAndDoNotStopTheQueue() {
        CompletableFuture<TickBudget.Stats> failing = budget.submit("boom", deadline -> {
            throw new IllegalStateException("boom");
        });
        CompletableFuture<TickBudget.Stats> next = budget.submit("ok", deadline -> true);

        budget.tick(3_000_000);

        assertThat(failing).isCompletedExceptionally();
        assertThat(next).isCompleted();
    }

    @Test
    void slotGridMapsPositionsBackToSlots() {
        SlotGrid grid = new SlotGrid(1024, 32, 64);
        for (int slot : new int[] {0, 1, 31, 32, 500, grid.maxSlots() - 1}) {
            int[] placement = grid.placement(slot, 101, 77);
            assertThat(grid.slotAt(placement[0], placement[2])).isEqualTo(slot);
            assertThat(grid.slotAt(placement[0] + 100, placement[2] + 76)).isEqualTo(slot);
            assertThat(grid.slotAt(grid.cellMinX(slot), grid.cellMinZ(slot))).isEqualTo(slot);
        }
        assertThat(grid.slotAt(-1, 0)).isEqualTo(-1);
        assertThat(grid.slotAt(32 * 1024, 0)).isEqualTo(-1);
    }
}
