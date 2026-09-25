package gg.kumite.paper.kit;

import gg.kumite.paper.player.SettingsService;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/**
 * What a player actually gets for a kit: their kit-room arrangement or layout, with their armor trim.
 */
public final class Loadouts {

    private final KitService kits;
    private final KitLayoutService layouts;
    private final SettingsService settings;

    public Loadouts(KitService kits, KitLayoutService layouts, SettingsService settings) {
        this.kits = kits;
        this.layouts = layouts;
        this.settings = settings;
    }

    /** The kit's 41 slots for the player (copies). */
    public ItemStack[] items(UUID player, LoadedKit kit) {
        ItemStack[] items = layouts.itemsFor(player, kit, kits.room(kit.id()));
        Trims.apply(items, settings.get(player).trim(kit.id()));
        return items;
    }

    /** The player's armor trim for a kit, or {@code null}. */
    public String trim(UUID player, LoadedKit kit) {
        return settings.get(player).trim(kit.id());
    }
}
