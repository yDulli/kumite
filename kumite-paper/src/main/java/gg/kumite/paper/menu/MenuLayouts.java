package gg.kumite.paper.menu;

import java.util.Map;

/**
 * The menu layouts and click sounds from menus.yml; replaced as a whole on reload.
 */
public final class MenuLayouts {

    private static final MenuLayout AUTOMATIC = new MenuLayout(0, null, null, Map.of());

    private volatile MenuSettings settings;

    public MenuLayouts(MenuSettings settings) {
        this.settings = settings;
    }

    public void apply(MenuSettings settings) {
        this.settings = settings;
    }

    /** The layout of a menu; unknown menus fill their content from slot 0 in as many rows as needed. */
    public MenuLayout get(String menu) {
        return settings.layouts().getOrDefault(menu, AUTOMATIC);
    }

    public MenuSounds sounds() {
        return settings.sounds();
    }
}
