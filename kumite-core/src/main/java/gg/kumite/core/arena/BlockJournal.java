package gg.kumite.core.arena;

import gg.kumite.core.util.LongHashSet;
import java.util.function.LongConsumer;

/**
 * Records every block position that changed in an arena instance while it was in use. On reset only these
 * positions are restored from the template.
 *
 * <p>Once more than {@code limit} positions changed, the journal stops recording and reports an overflow: restoring
 * that many single blocks would be slower than rebuilding the whole slot. Called from event handlers on the main
 * thread; recording does not allocate.
 */
public final class BlockJournal {

    private final LongHashSet positions = new LongHashSet(256);
    private final int limit;
    private boolean overflowed;

    public BlockJournal(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be positive");
        }
        this.limit = limit;
    }

    /** Records a changed position (world coordinates). */
    public void record(int x, int y, int z) {
        if (overflowed) {
            return;
        }
        positions.add(BlockPositions.pack(x, y, z));
        if (positions.size() > limit) {
            overflowed = true;
            positions.clear();
        }
    }

    /** Records a position and the blocks directly above and below it (two-block plants, doors, supports). */
    public void recordColumn(int x, int y, int z) {
        record(x, y - 1, z);
        record(x, y, z);
        record(x, y + 1, z);
    }

    /** Returns whether too many blocks changed and the slot has to be rebuilt completely. */
    public boolean overflowed() {
        return overflowed;
    }

    /** Number of recorded positions (0 after an overflow). */
    public int size() {
        return positions.size();
    }

    public boolean isEmpty() {
        return !overflowed && positions.isEmpty();
    }

    /** Visits every recorded position as a packed long (see {@link BlockPositions}). */
    public void forEach(LongConsumer action) {
        positions.forEach(action);
    }

    public long[] toArray() {
        return positions.toArray();
    }

    public void clear() {
        positions.clear();
        overflowed = false;
    }
}
