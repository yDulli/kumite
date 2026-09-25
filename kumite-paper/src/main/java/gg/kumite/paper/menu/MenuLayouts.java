package gg.kumite.paper.menu;

import java.util.Map;

/**
 * The menu layouts from menus.yml; replaced as a whole on reload.
 */
public final class MenuLayouts {

    private static final MenuLayout AUTOMATIC = new MenuLayout(0, null, Map.of());

    private volatile Map<String, MenuLayout> layouts;

    public MenuLayouts(Map<String, MenuLayout> layouts) {
        this.layouts = Map.copyOf(layouts);
    }

    public void apply(Map<String, MenuLayout> layouts) {
        this.layouts = Map.copyOf(layouts);
    }

    /** The layout of a menu; unknown menus fill their content from slot 0 in as many rows as needed. */
    public MenuLayout get(String menu) {
        return layouts.getOrDefault(menu, AUTOMATIC);
    }
}
