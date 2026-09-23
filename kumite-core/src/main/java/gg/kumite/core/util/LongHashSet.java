package gg.kumite.core.util;

import java.util.Arrays;
import java.util.function.LongConsumer;

/**
 * Open-addressing hash set of primitive {@code long}s. Adding does not allocate unless the table grows, which
 * keeps event handlers in hot tick paths free of boxing garbage.
 */
public final class LongHashSet {

    private static final long EMPTY = Long.MIN_VALUE;
    private static final float LOAD_FACTOR = 0.6f;

    private long[] table;
    private int size;
    private boolean containsEmptyMarker;

    public LongHashSet() {
        this(64);
    }

    public LongHashSet(int expectedSize) {
        int capacity = Integer.highestOneBit(Math.max(16, (int) (expectedSize / LOAD_FACTOR)) - 1) << 1;
        table = new long[capacity];
        Arrays.fill(table, EMPTY);
    }

    /** Adds the value; returns whether it was not yet present. */
    public boolean add(long value) {
        if (value == EMPTY) {
            if (containsEmptyMarker) {
                return false;
            }
            containsEmptyMarker = true;
            size++;
            return true;
        }
        int mask = table.length - 1;
        int index = mix(value) & mask;
        while (true) {
            long current = table[index];
            if (current == EMPTY) {
                table[index] = value;
                if (++size > table.length * LOAD_FACTOR) {
                    grow();
                }
                return true;
            }
            if (current == value) {
                return false;
            }
            index = (index + 1) & mask;
        }
    }

    public boolean contains(long value) {
        if (value == EMPTY) {
            return containsEmptyMarker;
        }
        int mask = table.length - 1;
        int index = mix(value) & mask;
        while (true) {
            long current = table[index];
            if (current == EMPTY) {
                return false;
            }
            if (current == value) {
                return true;
            }
            index = (index + 1) & mask;
        }
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public void forEach(LongConsumer action) {
        if (containsEmptyMarker) {
            action.accept(EMPTY);
        }
        for (long value : table) {
            if (value != EMPTY) {
                action.accept(value);
            }
        }
    }

    /** Copies the values into a new array (order unspecified). */
    public long[] toArray() {
        long[] out = new long[size];
        int[] index = {0};
        forEach(value -> out[index[0]++] = value);
        return out;
    }

    public void clear() {
        Arrays.fill(table, EMPTY);
        size = 0;
        containsEmptyMarker = false;
    }

    private void grow() {
        long[] old = table;
        table = new long[old.length * 2];
        Arrays.fill(table, EMPTY);
        int mask = table.length - 1;
        for (long value : old) {
            if (value == EMPTY) {
                continue;
            }
            int index = mix(value) & mask;
            while (table[index] != EMPTY) {
                index = (index + 1) & mask;
            }
            table[index] = value;
        }
    }

    private static int mix(long value) {
        long h = value * 0x9E3779B97F4A7C15L;
        return (int) (h ^ (h >>> 32));
    }
}
