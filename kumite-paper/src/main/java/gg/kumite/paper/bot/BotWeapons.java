package gg.kumite.paper.bot;

import gg.kumite.core.bot.AttackCooldown;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/**
 * Melee damage and attack speed of a bot's weapon, the same as for a player's hit with it (attack cooldown included).
 */
final class BotWeapons {

    /** A punch. */
    static final double FIST = 1;
    /** Attacks per second with an empty hand (or an item that is no weapon). */
    static final double FIST_SPEED = 4;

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
            case MACE -> 6;
            default -> 0;
        };
    }

    /** Attacks per second of the weapon (Minecraft 1.9+ values). */
    static double attackSpeed(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return FIST_SPEED;
        }
        return switch (item.getType()) {
            case WOODEN_SWORD, STONE_SWORD, IRON_SWORD, GOLDEN_SWORD, DIAMOND_SWORD, NETHERITE_SWORD -> 1.6;
            case WOODEN_AXE, STONE_AXE -> 0.8;
            case IRON_AXE -> 0.9;
            case GOLDEN_AXE, DIAMOND_AXE, NETHERITE_AXE -> 1.0;
            case TRIDENT -> 1.1;
            case MACE -> 0.6;
            default -> FIST_SPEED;
        };
    }

    /** Damage of one hit with the item at that charge (Sharpness included), a punch without weapon. */
    static double damage(ItemStack item, double charge) {
        if (item == null || item.isEmpty() || baseDamage(item.getType()) == 0) {
            return AttackCooldown.damage(FIST, 0, charge);
        }
        int sharpness = item.getEnchantmentLevel(Enchantment.SHARPNESS);
        return AttackCooldown.damage(baseDamage(item.getType()), sharpness > 0 ? 0.5 * sharpness + 0.5 : 0, charge);
    }
}
