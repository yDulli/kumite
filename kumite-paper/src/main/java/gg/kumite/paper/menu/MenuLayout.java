package gg.kumite.paper.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;

/**
 * The layout of one menu from menus.yml.
 *
 * @param rows   height in rows (1–6), 0 = as many as the content needs
 * @param border item for the empty slots of the outer frame, or {@code null}
 * @param filler item for all other empty slots, or {@code null}
 * @param slots  named slots; single buttons use the first entry, content lists are filled in order
 */
public record MenuLayout(int rows, Material border, Material filler, Map<String, List<Integer>> slots) {

    public MenuLayout {
        slots = Map.copyOf(slots);
        if (rows < 0 || rows > 6) {
            throw new IllegalArgumentException("rows must be between 0 and 6");
        }
    }

    /**
     * Rows needed for the content (used when {@code rows} is 0): enough for the highest used slot, plus a bottom row
     * when the menu has a frame.
     */
    public int rows(int contentSize, String contentSlots) {
        if (rows > 0) {
            return rows;
        }
        int highest = 0;
        for (int slot : content(contentSlots, contentSize, 54)) {
            highest = Math.max(highest, slot);
        }
        for (Map.Entry<String, List<Integer>> entry : slots.entrySet()) {
            if (!entry.getKey().equals(contentSlots)) {
                for (int slot : entry.getValue()) {
                    highest = Math.max(highest, slot);
                }
            }
        }
        int needed = highest / 9 + 1;
        if (border != null) {
            needed = Math.max(3, needed + 1);
        }
        return Math.clamp(needed, 1, 6);
    }

    /** The slot of a single button, or {@code fallback}. A negative value hides the button. */
    public int slot(String name, int fallback) {
        List<Integer> configured = slots.get(name);
        return configured == null || configured.isEmpty() ? fallback : configured.getFirst();
    }

    /**
     * The slots for a list of entries; empty in the config means "one after another from slot 0".
     *
     * @param size number of entries to place
     */
    public List<Integer> content(String name, int size, int menuSize) {
        List<Integer> configured = slots.getOrDefault(name, List.of());
        List<Integer> result = new ArrayList<>();
        if (configured.isEmpty()) {
            for (int slot = 0; slot < size && slot < menuSize; slot++) {
                result.add(slot);
            }
            return result;
        }
        for (int slot : configured) {
            if (result.size() >= size) {
                break;
            }
            if (slot >= 0 && slot < menuSize) {
                result.add(slot);
            }
        }
        return result;
    }

    /** Whether a slot belongs to the outer frame of a menu with this many slots. */
    public static boolean isFrame(int slot, int menuSize) {
        int row = slot / 9;
        int column = slot % 9;
        return row == 0 || row == menuSize / 9 - 1 || column == 0 || column == 8;
    }
}
