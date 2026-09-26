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
 * @param center short lists sit in the middle: the rows in the middle of the list's rows, a last row that is not
 *               full centered in it
 */
public record MenuLayout(int rows, Material border, Material filler, Map<String, List<Integer>> slots, boolean center) {

    public MenuLayout {
        slots = Map.copyOf(slots);
        if (rows < 0 || rows > 6) {
            throw new IllegalArgumentException("rows must be between 0 and 6");
        }
    }

    public MenuLayout(int rows, Material border, Material filler, Map<String, List<Integer>> slots) {
        this(rows, border, filler, slots, false);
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
        List<Integer> usable = configured.stream().filter(slot -> slot >= 0 && slot < menuSize).toList();
        if (center && size < usable.size()) {
            return centered(usable, size);
        }
        for (int slot : usable) {
            if (result.size() >= size) {
                break;
            }
            result.add(slot);
        }
        return result;
    }

    /**
     * {@code size} slots from the middle of {@code slots}: the list is split into rows (runs of slots in the same menu
     * row); the fewest rows that hold everything are taken from the middle, and a last row that is not full is
     * centered in its row – with a gap in the middle where an even number can't sit exactly in the center.
     */
    static List<Integer> centered(List<Integer> slots, int size) {
        List<List<Integer>> rows = new ArrayList<>();
        for (int slot : slots) {
            if (rows.isEmpty() || rows.getLast().getLast() / 9 != slot / 9) {
                rows.add(new ArrayList<>());
            }
            rows.getLast().add(slot);
        }
        for (int count = 1; count <= rows.size(); count++) {
            int first = (rows.size() - count) / 2;
            int capacity = 0;
            for (int row = first; row < first + count; row++) {
                capacity += rows.get(row).size();
            }
            if (capacity < size) {
                continue;
            }
            List<Integer> result = new ArrayList<>();
            for (int row = first; row < first + count && result.size() < size; row++) {
                List<Integer> slotsOfRow = rows.get(row);
                int left = size - result.size();
                if (left >= slotsOfRow.size()) {
                    result.addAll(slotsOfRow);
                } else {
                    result.addAll(middle(slotsOfRow, left));
                }
            }
            return result;
        }
        return slots.subList(0, Math.min(size, slots.size()));
    }

    /** {@code count} slots from the middle of one row. */
    private static List<Integer> middle(List<Integer> row, int count) {
        int width = row.size();
        if (width % 2 == 1 && count % 2 == 0) {
            // An even number in an odd row: leave the center slot free, so both halves mirror each other.
            int start = (width - count - 1) / 2;
            List<Integer> result = new ArrayList<>(row.subList(start, start + count / 2));
            result.addAll(row.subList(start + count / 2 + 1, start + count + 1));
            return result;
        }
        int start = (width - count) / 2;
        return row.subList(start, start + count);
    }

    /** Whether a slot belongs to the outer frame of a menu with this many slots. */
    public static boolean isFrame(int slot, int menuSize) {
        int row = slot / 9;
        int column = slot % 9;
        return row == 0 || row == menuSize / 9 - 1 || column == 0 || column == 8;
    }
}
