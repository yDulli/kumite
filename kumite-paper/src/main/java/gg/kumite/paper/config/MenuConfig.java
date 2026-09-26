package gg.kumite.paper.config;

import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSettings;
import gg.kumite.paper.menu.MenuSounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Reads menus.yml: a {@link MenuLayout} per menu and the click sounds. Invalid entries are skipped with a warning.
 */
public final class MenuConfig {

    private MenuConfig() {
    }

    public static MenuSettings parse(ConfigurationSection yaml, List<String> warnings) {
        Map<String, MenuLayout> layouts = new HashMap<>();
        for (String id : yaml.getKeys(false)) {
            ConfigurationSection menu = yaml.getConfigurationSection(id);
            if (menu == null || id.equals("sounds")) {
                continue;
            }
            int rows = menu.getInt("rows", 0);
            if (rows < 0 || rows > 6) {
                warnings.add("menus.yml: " + id + ".rows must be between 0 and 6, using 0");
                rows = 0;
            }
            Material border = decoration(menu, id, "border", warnings);
            Material filler = decoration(menu, id, "filler", warnings);
            Map<String, List<Integer>> slots = new HashMap<>();
            ConfigurationSection slotSection = menu.getConfigurationSection("slots");
            if (slotSection != null) {
                for (String name : slotSection.getKeys(false)) {
                    try {
                        slots.put(name, slots(slotSection.get(name)));
                    } catch (IllegalArgumentException e) {
                        warnings.add("menus.yml: " + id + ".slots." + name + " – " + e.getMessage() + ", skipped");
                    }
                }
            }
            layouts.put(id.toLowerCase(Locale.ROOT), new MenuLayout(rows, border, filler, slots,
                    menu.getBoolean("center", false)));
        }
        return new MenuSettings(layouts, MenuSounds.parse(yaml.getConfigurationSection("sounds"), warnings));
    }

    /** A decoration material ("" = none). */
    private static Material decoration(ConfigurationSection menu, String id, String key, List<String> warnings) {
        String name = menu.getString(key, "").strip();
        if (name.isEmpty()) {
            return null;
        }
        Material material = Material.matchMaterial(name);
        // Whether it is an item (not e.g. water) needs the server's registries; Menu#fill checks that.
        if (material == null || HotbarSettings.isAir(material) || material.isLegacy()) {
            warnings.add("menus.yml: " + id + "." + key + " '" + name + "' is not an item, using none");
            return null;
        }
        return material;
    }

    /** A number, a range like "10-16" or a list of both. */
    static List<Integer> slots(Object value) {
        List<Integer> slots = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object entry : list) {
                slots.addAll(slots(entry));
            }
            return slots;
        }
        String text = String.valueOf(value).strip();
        int dash = text.indexOf('-', 1);
        try {
            if (dash > 0) {
                int from = Integer.parseInt(text.substring(0, dash).strip());
                int to = Integer.parseInt(text.substring(dash + 1).strip());
                if (from > to) {
                    throw new IllegalArgumentException("range '" + text + "' goes backwards");
                }
                for (int slot = from; slot <= to; slot++) {
                    slots.add(check(slot));
                }
            } else {
                int slot = Integer.parseInt(text);
                slots.add(slot < 0 ? -1 : check(slot));
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + text + "' is not a slot number or range");
        }
        return slots;
    }

    private static int check(int slot) {
        if (slot > 53) {
            throw new IllegalArgumentException("slot " + slot + " is outside the menu (0–53)");
        }
        return slot;
    }
}
