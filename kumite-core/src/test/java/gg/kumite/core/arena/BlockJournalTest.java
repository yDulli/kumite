package gg.kumite.core.arena;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.util.LongHashSet;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BlockJournalTest {

    @Test
    void recordsEachPositionOnce() {
        BlockJournal journal = new BlockJournal(100);

        journal.record(10, 64, -20);
        journal.record(10, 64, -20);
        journal.record(-3_000_000, -64, 29_999_999);

        assertThat(journal.size()).isEqualTo(2);
        Set<String> positions = new HashSet<>();
        journal.forEach(packed -> positions.add(BlockPositions.x(packed) + "," + BlockPositions.y(packed) + ","
                + BlockPositions.z(packed)));
        assertThat(positions).containsExactlyInAnyOrder("10,64,-20", "-3000000,-64,29999999");
    }

    @Test
    void recordColumnAddsTheBlocksAboveAndBelow() {
        BlockJournal journal = new BlockJournal(100);

        journal.recordColumn(0, 70, 0);

        assertThat(journal.size()).isEqualTo(3);
    }

    @Test
    void overflowsAfterTheLimitAndStopsRecording() {
        BlockJournal journal = new BlockJournal(10);
        for (int i = 0; i < 10; i++) {
            journal.record(i, 64, 0);
        }
        assertThat(journal.overflowed()).isFalse();

        journal.record(99, 64, 0);
        journal.record(100, 64, 0);

        assertThat(journal.overflowed()).isTrue();
        assertThat(journal.size()).isZero();
        assertThat(journal.isEmpty()).isFalse();

        journal.clear();
        assertThat(journal.overflowed()).isFalse();
        assertThat(journal.isEmpty()).isTrue();
    }

    @Test
    void packedPositionsRoundTripOverTheWholeWorld() {
        Random random = new Random(1);
        for (int i = 0; i < 10_000; i++) {
            int x = random.nextInt(60_000_000) - 30_000_000;
            int y = random.nextInt(4064) - 2032;
            int z = random.nextInt(60_000_000) - 30_000_000;

            long packed = BlockPositions.pack(x, y, z);

            assertThat(BlockPositions.x(packed)).isEqualTo(x);
            assertThat(BlockPositions.y(packed)).isEqualTo(y);
            assertThat(BlockPositions.z(packed)).isEqualTo(z);
        }
    }

    @Test
    void longHashSetBehavesLikeASet() {
        Random random = new Random(3);
        LongHashSet set = new LongHashSet(4);
        Set<Long> reference = new HashSet<>();
        for (int i = 0; i < 50_000; i++) {
            long value = random.nextInt(20_000) - 10_000L;
            if (i % 1000 == 0) {
                value = Long.MIN_VALUE; // the internal empty marker must still work as a value
            }
            assertThat(set.add(value)).isEqualTo(reference.add(value));
        }
        assertThat(set.size()).isEqualTo(reference.size());
        for (long value : set.toArray()) {
            assertThat(reference).contains(value);
        }
        assertThat(set.contains(123_456_789L)).isFalse();
        set.clear();
        assertThat(set.isEmpty()).isTrue();
        assertThat(set.contains(Long.MIN_VALUE)).isFalse();
    }
}
