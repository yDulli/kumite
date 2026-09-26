package gg.kumite.paper.menu;

import java.util.Map;

/**
 * Everything from menus.yml: the layout of every menu and the click sounds.
 */
public record MenuSettings(Map<String, MenuLayout> layouts, MenuSounds sounds) {

    public MenuSettings {
        layouts = Map.copyOf(layouts);
    }
}
