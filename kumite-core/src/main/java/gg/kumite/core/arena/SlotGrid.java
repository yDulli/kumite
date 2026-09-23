package gg.kumite.core.arena;

/**
 * Lays arena slots out in a square grid of cells. Slot {@code i} lives in column {@code i % columns}, row
 * {@code i / columns}; each cell is {@code spacing} blocks wide. The large spacing keeps instances out of each
 * other's view distance, and the position of any block maps back to its slot in O(1).
 *
 * @param spacing cell edge length in blocks
 * @param columns cells per row (the grid holds {@code columns²} slots)
 * @param baseY   y level of the lowest template layer
 */
public record SlotGrid(int spacing, int columns, int baseY) {

    public SlotGrid {
        if (spacing < 128) {
            throw new IllegalArgumentException("slot spacing must be at least 128 blocks");
        }
        if (columns < 1 || (long) columns * spacing > 25_000_000L) {
            throw new IllegalArgumentException("grid does not fit into the world");
        }
    }

    public int maxSlots() {
        return columns * columns;
    }

    /** Minimum x of the slot's cell. */
    public int cellMinX(int slot) {
        return (slot % columns) * spacing;
    }

    /** Minimum z of the slot's cell. */
    public int cellMinZ(int slot) {
        return (slot / columns) * spacing;
    }

    /** Returns the slot whose cell contains the position, or -1. */
    public int slotAt(int x, int z) {
        int column = Math.floorDiv(x, spacing);
        int row = Math.floorDiv(z, spacing);
        if (column < 0 || row < 0 || column >= columns || row >= columns) {
            return -1;
        }
        return row * columns + column;
    }

    /**
     * Where a template of the given size is placed inside a slot's cell: centered horizontally, at {@link #baseY()}.
     *
     * @return the world position of the template's minimum corner as {x, y, z}
     */
    public int[] placement(int slot, int sizeX, int sizeZ) {
        return new int[] {
                cellMinX(slot) + (spacing - sizeX) / 2,
                baseY,
                cellMinZ(slot) + (spacing - sizeZ) / 2};
    }

    /** Largest template edge that still leaves {@code margin} blocks of air to the cell border on each side. */
    public int maxTemplateEdge(int margin) {
        return spacing - 2 * margin;
    }
}
