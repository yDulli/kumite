package gg.kumite.paper.bot;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/**
 * Melee damage of a bot's hits, like a player's fully charged hit with the same weapon.
 */
final class BotWeapons {

    /** A punch. */
    static final double FIST = 1;

    private BotWeapons() {
    }

    /** Damage of the weapon without enchantments (Minecraft 1.9+ values), 0 for items that are no weapon. */
    static double baseDamage(Material material) {
        return switch (material) {
            case WOODEN_SWORD, GOLDEN_SWORD -> 4;
            case STONE_SWORD -> 5;
            case IRON_SWORD -> 6;
            case DIAMOND_SWORD -> 7;
            case NETHERITE_SWORD -> 8;
            case WOODEN_AXE, GOLDEN_AXE -> 7;
            case STONE_AXE, IRON_AXE, DIAMOND_AXE -> 9;
            case NETHERITE_AXE -> 10;
            case TRIDENT -> 9;
            default -> 0;
        };
    }

    /** Damage of one hit with the item (Sharpness included), a punch without weapon. */
    static double damage(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return FIST;
        }
        double base = baseDamage(item.getType());
        if (base == 0) {
            return FIST;
        }
        int sharpness = item.getEnchantmentLevel(Enchantment.SHARPNESS);
        return base + (sharpness > 0 ? 0.5 * sharpness + 0.5 : 0);
    }
}
