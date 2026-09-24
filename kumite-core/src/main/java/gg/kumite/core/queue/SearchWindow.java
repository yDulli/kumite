package gg.kumite.core.queue;

/**
 * The rating range a ranked player accepts: {@code start}, widened by {@code step} every {@code stepMillis} of
 * waiting, up to {@code max}.
 *
 * @param start      range right after joining
 * @param step       widening per interval
 * @param stepMillis length of one interval
 * @param max        largest range
 */
public record SearchWindow(int start, int step, long stepMillis, int max) {

    public static final SearchWindow DEFAULT = new SearchWindow(75, 25, 5_000, 500);

    public SearchWindow {
        if (start < 0 || step < 0 || stepMillis <= 0 || max < start) {
            throw new IllegalArgumentException("Invalid search window: need 0 <= start <= max, step >= 0, interval > 0");
        }
    }

    /** The accepted rating difference after waiting {@code waitedMillis}. */
    public int range(long waitedMillis) {
        long steps = Math.max(0, waitedMillis) / stepMillis;
        return (int) Math.min(max, start + steps * step);
    }
}
