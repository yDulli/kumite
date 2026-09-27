package gg.kumite.paper.config;

import java.time.Duration;

/**
 * Arena instance settings from config.yml.
 *
 * @param slotSpacing       distance between instances in blocks
 * @param maxInstances      maximum number of instances
 * @param baseY             y level of the lowest template layer
 * @param tickBudget        main-thread time per tick for copying and resetting
 * @param warmInstances     ready copies per arena built ahead of time
 * @param maxJournalEntries changed blocks above which an instance is rebuilt instead of restored
 * @param verifyAfterReset  compare every block with the template after a reset
 * @param fireSpread        fire spreads and burns blocks
 * @param viewDistance      view distance in the arena world in chunks, 0 = the server's
 * @param simulationDistance simulation distance in the arena world in chunks (at most the view distance), 0 = the
 *                           server's
 * @param idleRelease       ready copies beyond the warm ones are given up after this long unused, zero = never
 */
public record ArenaSettings(
        int slotSpacing,
        int maxInstances,
        int baseY,
        Duration tickBudget,
        int warmInstances,
        int maxJournalEntries,
        boolean verifyAfterReset,
        boolean fireSpread,
        int viewDistance,
        int simulationDistance,
        Duration idleRelease
) {

    /**
     * Air kept between an arena and its cell border on each side. Small on purpose: every copy keeps the chunks around
     * it loaded (a plugin ticket loads a ring of about 13 chunks), and close copies share that ring (M8 load test).
     */
    public static final int CELL_MARGIN = 64;

    /** Widest arena that fits into a slot. */
    public int maxArenaWidth() {
        return slotSpacing - 2 * CELL_MARGIN;
    }
}
