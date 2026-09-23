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
 */
public record ArenaSettings(
        int slotSpacing,
        int maxInstances,
        int baseY,
        Duration tickBudget,
        int warmInstances,
        int maxJournalEntries,
        boolean verifyAfterReset,
        boolean fireSpread
) {

    /** Air kept between an arena and its cell border on each side. */
    public static final int CELL_MARGIN = 128;

    /** Widest arena that fits into a slot. */
    public int maxArenaWidth() {
        return slotSpacing - 2 * CELL_MARGIN;
    }
}
