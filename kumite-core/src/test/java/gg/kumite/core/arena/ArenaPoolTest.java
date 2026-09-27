package gg.kumite.core.arena;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.kumite.core.arena.ArenaPool.Allocation;
import gg.kumite.core.arena.ArenaPool.State;
import org.junit.jupiter.api.Test;

class ArenaPoolTest {

    @Test
    void buildsNewSlotsAndReusesReadyCopies() {
        ArenaPool pool = new ArenaPool(4);

        Allocation first = pool.allocate("dojo", "h1", true, 1);
        assertThat(first).isInstanceOfSatisfying(Allocation.Build.class, build -> {
            assertThat(build.slot().index()).isZero();
            assertThat(build.previousContent()).isNull();
        });
        ArenaPool.Slot slot = ((Allocation.Build) first).slot();
        pool.markBuilt(slot);
        pool.markInUse(slot, 1);
        pool.markResetting(slot);
        pool.markReset(slot);

        Allocation second = pool.allocate("dojo", "h1", true, 2);

        assertThat(second).isInstanceOfSatisfying(Allocation.Reuse.class, reuse -> assertThat(reuse.slot()).isSameAs(slot));
        assertThat(slot.state()).isEqualTo(State.IN_USE);
        assertThat(slot.uses()).isEqualTo(2);
    }

    @Test
    void idleCopiesBeyondTheWarmOnesAreReleasedAndClearedOnTheNextBuild() {
        ArenaPool pool = new ArenaPool(4);
        ArenaPool.Slot[] slots = new ArenaPool.Slot[3];
        for (int i = 0; i < 3; i++) {
            slots[i] = ((Allocation.Build) pool.allocate("dojo", "h1", false, 0)).slot();
            pool.markBuilt(slots[i], 1_000);
        }
        // Slot 2 was used (and reset) later than the others.
        pool.markInUse(slots[2], 5_000);
        pool.markResetting(slots[2]);
        pool.markReset(slots[2], 6_000);

        assertThat(pool.idle(10_000, 60_000, 1)).isEmpty();
        assertThat(pool.idle(61_000, 60_000, 1)).containsExactlyInAnyOrder(slots[0], slots[1]);
        assertThat(pool.idle(61_000, 60_000, 3)).isEmpty();

        pool.markReleased(slots[0]);
        assertThat(slots[0].state()).isEqualTo(State.EMPTY);
        assertThat(pool.allocate("temple", "h2", false, 70_000)).isInstanceOfSatisfying(Allocation.Build.class, build -> {
            assertThat(build.slot()).isSameAs(slots[0]);
            assertThat(build.previousContent()).isEqualTo("dojo");
        });
    }

    @Test
    void warmUpNeverTakesReadyCopiesOrReplacesOtherTemplates() {
        ArenaPool pool = new ArenaPool(1);
        ArenaPool.Slot slot = ((Allocation.Build) pool.allocate("dojo", "h1", false, 0)).slot();
        pool.markBuilt(slot);

        assertThat(pool.allocate("dojo", "h1", false, 1)).isInstanceOf(Allocation.Unavailable.class);
        assertThat(pool.allocate("temple", "h2", false, 1)).isInstanceOf(Allocation.Unavailable.class);
        assertThat(slot.state()).isEqualTo(State.READY);
    }

    @Test
    void replacesTheLeastRecentlyUsedReadySlotWhenFull() {
        ArenaPool pool = new ArenaPool(2);
        ArenaPool.Slot a = build(pool, "dojo", 10);
        ArenaPool.Slot b = build(pool, "dojo", 5);

        Allocation allocation = pool.allocate("temple", "t1", true, 20);

        assertThat(allocation).isInstanceOfSatisfying(Allocation.Build.class, build -> {
            assertThat(build.slot()).isSameAs(b);
            assertThat(build.previousContent()).isEqualTo("dojo");
        });
        assertThat(a.state()).isEqualTo(State.READY);
    }

    @Test
    void isUnavailableWhenEverySlotIsBusy() {
        ArenaPool pool = new ArenaPool(1);
        pool.allocate("dojo", "h1", true, 0);

        assertThat(pool.allocate("dojo", "h1", true, 1)).isInstanceOf(Allocation.Unavailable.class);
    }

    @Test
    void invalidatedTemplatesAreClearedBeforeTheSlotIsReused() {
        ArenaPool pool = new ArenaPool(1);
        ArenaPool.Slot slot = build(pool, "dojo", 0);

        assertThat(pool.invalidate("dojo")).isEqualTo(1);
        Allocation allocation = pool.allocate("dojo", "h2", true, 1);

        assertThat(allocation).isInstanceOfSatisfying(Allocation.Build.class, build -> {
            assertThat(build.slot()).isSameAs(slot);
            assertThat(build.previousContent()).isEqualTo("dojo");
        });
        assertThat(pool.isOutdated(slot, "h2")).isFalse();
        assertThat(pool.isOutdated(slot, "h1")).isTrue();
    }

    @Test
    void rejectsInvalidTransitions() {
        ArenaPool pool = new ArenaPool(1);
        ArenaPool.Slot slot = ((Allocation.Build) pool.allocate("dojo", "h1", true, 0)).slot();

        assertThatThrownBy(() -> pool.markResetting(slot)).isInstanceOf(IllegalStateException.class);
    }

    private static ArenaPool.Slot build(ArenaPool pool, String template, long lastUsed) {
        ArenaPool.Slot slot = ((Allocation.Build) pool.allocate(template, "h1", false, lastUsed)).slot();
        pool.markBuilt(slot);
        pool.markInUse(slot, lastUsed);
        pool.markResetting(slot);
        pool.markReset(slot);
        return slot;
    }
}
