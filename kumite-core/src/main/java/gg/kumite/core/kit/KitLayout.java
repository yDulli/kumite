package gg.kumite.core.kit;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;

/**
 * A player's arrangement of a kit's 36 storage slots (hotbar + main inventory). Armor and off-hand keep the kit's
 * positions.
 *
 * <p>The layout is a permutation: for every target slot it stores which kit slot's item goes there. Because it
 * only ever moves the kit's own items, a layout can never add, remove or duplicate items.
 */
public final class KitLayout {

    /** Hotbar (0-8) plus main inventory (9-35). */
    public static final int STORAGE_SLOTS = 36;

    private final int[] sources;

    private KitLayout(int[] sources) {
        this.sources = sources;
    }

    /** The kit's own arrangement. */
    public static KitLayout identity() {
        int[] sources = new int[STORAGE_SLOTS];
        for (int i = 0; i < STORAGE_SLOTS; i++) {
            sources[i] = i;
        }
        return new KitLayout(sources);
    }

    /** Kit slot whose item goes into the given target slot, or -1 for an empty slot. */
    public int source(int targetSlot) {
        return sources[targetSlot];
    }

    /** Returns whether this layout places the kit exactly as defined (nothing needs to be stored). */
    public boolean isIdentityFor(List<?> kitStorage) {
        for (int target = 0; target < STORAGE_SLOTS; target++) {
            int expected = kitStorage.get(target) == null ? -1 : target;
            if (sources[target] != expected) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns whether this layout is a valid permutation of the given kit: every non-empty kit slot is used exactly
     * once and nothing else. Layouts become invalid when an admin changes a kit.
     */
    public boolean isValidFor(List<?> kitStorage) {
        boolean[] used = new boolean[STORAGE_SLOTS];
        for (int source : sources) {
            if (source == -1) {
                continue;
            }
            if (source < 0 || source >= STORAGE_SLOTS || used[source] || kitStorage.get(source) == null) {
                return false;
            }
            used[source] = true;
        }
        for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
            if (kitStorage.get(slot) != null && !used[slot]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Applies the layout to a kit's storage slots.
     *
     * @param kitStorage 36 kit items, {@code null} for empty
     * @return 36 items in the player's arrangement
     */
    public <T> List<T> arrange(List<T> kitStorage) {
        @SuppressWarnings("unchecked")
        T[] arranged = (T[]) new Object[STORAGE_SLOTS];
        for (int target = 0; target < STORAGE_SLOTS; target++) {
            int source = sources[target];
            arranged[target] = source == -1 ? null : kitStorage.get(source);
        }
        return Arrays.asList(arranged);
    }

    /**
     * Works out the layout from how a player arranged the kit's items.
     *
     * @param kitStorage 36 kit items, {@code null} for empty
     * @param arranged   36 items as the player arranged them, {@code null} for empty
     * @param same       whether two items are interchangeable (same item and amount)
     * @return the layout, or empty if the arrangement contains items the kit does not have or misses some
     */
    public static <T> Optional<KitLayout> solve(List<T> kitStorage, List<T> arranged, BiPredicate<T, T> same) {
        if (kitStorage.size() != STORAGE_SLOTS || arranged.size() != STORAGE_SLOTS) {
            throw new IllegalArgumentException("Both lists need exactly " + STORAGE_SLOTS + " slots");
        }
        int[] sources = new int[STORAGE_SLOTS];
        boolean[] used = new boolean[STORAGE_SLOTS];
        for (int target = 0; target < STORAGE_SLOTS; target++) {
            T item = arranged.get(target);
            if (item == null) {
                sources[target] = -1;
                continue;
            }
            int match = -1;
            // Prefer the item's original slot so that untouched items keep their identity.
            if (!used[target] && kitStorage.get(target) != null && same.test(kitStorage.get(target), item)) {
                match = target;
            }
            for (int source = 0; match == -1 && source < STORAGE_SLOTS; source++) {
                if (!used[source] && kitStorage.get(source) != null && same.test(kitStorage.get(source), item)) {
                    match = source;
                }
            }
            if (match == -1) {
                return Optional.empty();
            }
            used[match] = true;
            sources[target] = match;
        }
        for (int source = 0; source < STORAGE_SLOTS; source++) {
            if (kitStorage.get(source) != null && !used[source]) {
                return Optional.empty();
            }
        }
        return Optional.of(new KitLayout(sources));
    }

    /** Compact text form for storage, e.g. {@code 3,1,-1,...}. */
    public String encode() {
        StringBuilder out = new StringBuilder(STORAGE_SLOTS * 3);
        for (int i = 0; i < STORAGE_SLOTS; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(sources[i]);
        }
        return out.toString();
    }

    /**
     * Parses {@link #encode()} output.
     *
     * @throws IllegalArgumentException if the text is malformed
     */
    public static KitLayout decode(String text) {
        String[] parts = text.split(",");
        if (parts.length != STORAGE_SLOTS) {
            throw new IllegalArgumentException("A layout has " + STORAGE_SLOTS + " slots, got " + parts.length);
        }
        int[] sources = new int[STORAGE_SLOTS];
        for (int i = 0; i < STORAGE_SLOTS; i++) {
            int source = Integer.parseInt(parts[i].strip());
            if (source < -1 || source >= STORAGE_SLOTS) {
                throw new IllegalArgumentException("Slot out of range: " + source);
            }
            sources[i] = source;
        }
        return new KitLayout(sources);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof KitLayout layout && Arrays.equals(sources, layout.sources);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(sources);
    }

    @Override
    public String toString() {
        return "KitLayout[" + encode() + "]";
    }
}
