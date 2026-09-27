package gg.kumite.paper.kit;

import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KitRules;
import gg.kumite.core.kit.WinCondition;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/**
 * The kits Kumite ships with, so a fresh server can start matches right away. They are written to {@code kits/}
 * on the first start (and by {@code /kumite kit defaults}); after that they are ordinary kits that owners can
 * change or delete.
 */
public final class DefaultKits {

    private static final int HELMET = 39;
    private static final int CHESTPLATE = 38;
    private static final int LEGGINGS = 37;
    private static final int BOOTS = 36;

    private DefaultKits() {
    }

    /** Every default kit, freshly built. Main thread (items need the server). */
    public static List<LoadedKit> all() {
        return List.of(noDebuff(), debuff(), buildUhc(), sumo(), gapple(), archer(), classic(), boxing(), soup(),
                axe(), mace(), crystal(), spleef(), vanilla());
    }

    private static KitRules rules(boolean build, boolean hunger, boolean naturalRegen, boolean fallDamage,
                                  Duration pearlCooldown, Duration maxDuration, String knockback) {
        return new KitRules(build, hunger, naturalRegen, fallDamage, pearlCooldown, maxDuration, knockback,
                KitRules.DEFAULT_HITS_TO_WIN, false, false);
    }

    private static final KitRules POT_RULES = rules(false, true, true, true, Duration.ofSeconds(15),
            Duration.ofMinutes(10), "default");

    private static LoadedKit noDebuff() {
        ItemStack[] items = potKit();
        return LoadedKit.of(new Kit("nodebuff", "<#E5484D>NoDebuff", "splash_potion", true, Set.of("classic"),
                WinCondition.DEATH, 1, POT_RULES), items);
    }

    private static LoadedKit debuff() {
        ItemStack[] items = potKit();
        items[31] = potion(Material.SPLASH_POTION, PotionType.POISON);
        items[32] = potion(Material.SPLASH_POTION, PotionType.POISON);
        items[33] = potion(Material.SPLASH_POTION, PotionType.SLOWNESS);
        items[34] = potion(Material.SPLASH_POTION, PotionType.SLOWNESS);
        return LoadedKit.of(new Kit("debuff", "<#A855F7>Debuff", "fermented_spider_eye", true, Set.of("classic"),
                WinCondition.DEATH, 1, POT_RULES), items);
    }

    /** Diamond armor, a sharp sword, pearls, speed, fire resistance, steak and healing potions. */
    private static ItemStack[] potKit() {
        ItemStack[] items = diamondArmor(2);
        items[BOOTS].addUnsafeEnchantment(Enchantment.FEATHER_FALLING, 4);
        items[0] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 3, Enchantment.FIRE_ASPECT, 2);
        items[1] = new ItemStack(Material.ENDER_PEARL, 16);
        items[2] = potion(Material.POTION, PotionType.STRONG_SWIFTNESS);
        items[3] = potion(Material.POTION, PotionType.LONG_FIRE_RESISTANCE);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        for (int slot : new int[] {4, 5, 6, 7}) {
            items[slot] = potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING);
        }
        for (int slot = 9; slot < 36; slot++) {
            items[slot] = slot == 17 || slot == 26 || slot == 35
                    ? potion(Material.POTION, PotionType.STRONG_SWIFTNESS)
                    : potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING);
        }
        return items;
    }

    private static LoadedKit buildUhc() {
        ItemStack[] items = diamondArmor(2);
        items[0] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 3);
        items[1] = unbreakable(new ItemStack(Material.FISHING_ROD));
        items[2] = enchanted(Material.BOW, Enchantment.POWER, 3);
        items[3] = new ItemStack(Material.COBBLESTONE, 64);
        items[4] = new ItemStack(Material.GOLDEN_APPLE, 6);
        items[5] = new ItemStack(Material.WATER_BUCKET);
        items[6] = new ItemStack(Material.LAVA_BUCKET);
        items[7] = new ItemStack(Material.OAK_PLANKS, 64);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        items[9] = new ItemStack(Material.ARROW, 32);
        items[10] = enchanted(Material.DIAMOND_PICKAXE, Enchantment.EFFICIENCY, 3);
        items[11] = enchanted(Material.DIAMOND_AXE, Enchantment.EFFICIENCY, 3);
        items[12] = new ItemStack(Material.WATER_BUCKET);
        items[13] = new ItemStack(Material.LAVA_BUCKET);
        items[14] = new ItemStack(Material.COBBLESTONE, 64);
        items[15] = new ItemStack(Material.OAK_PLANKS, 64);
        return LoadedKit.of(new Kit("builduhc", "<#F5C542>BuildUHC", "lava_bucket", true, Set.of("build"),
                WinCondition.DEATH, 1,
                rules(true, true, false, true, Duration.ZERO, Duration.ofMinutes(15), "default")), items);
    }

    private static LoadedKit sumo() {
        return LoadedKit.of(new Kit("sumo", "<#F2F2F2>Sumo", "lead", true, Set.of("sumo"), WinCondition.FALL, 1,
                rules(false, false, true, false, Duration.ZERO, Duration.ofMinutes(3), "sumo")),
                new ItemStack[LoadedKit.SIZE]);
    }

    private static LoadedKit gapple() {
        ItemStack[] items = diamondArmor(4);
        items[0] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 5);
        items[1] = new ItemStack(Material.GOLDEN_APPLE, 64);
        items[2] = potion(Material.POTION, PotionType.STRONG_STRENGTH);
        items[3] = potion(Material.POTION, PotionType.STRONG_SWIFTNESS);
        items[4] = potion(Material.POTION, PotionType.STRONG_STRENGTH);
        items[5] = potion(Material.POTION, PotionType.STRONG_SWIFTNESS);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        return LoadedKit.of(new Kit("gapple", "<#F59E0B>Gapple", "golden_apple", true, Set.of("classic"),
                WinCondition.DEATH, 1, POT_RULES), items);
    }

    private static LoadedKit archer() {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[HELMET] = enchanted(Material.LEATHER_HELMET, Enchantment.PROTECTION, 1);
        items[CHESTPLATE] = enchanted(Material.LEATHER_CHESTPLATE, Enchantment.PROTECTION, 1);
        items[LEGGINGS] = enchanted(Material.LEATHER_LEGGINGS, Enchantment.PROTECTION, 1);
        items[BOOTS] = enchanted(Material.LEATHER_BOOTS, Enchantment.PROTECTION, 1);
        items[0] = enchanted(Material.BOW, Enchantment.POWER, 2, Enchantment.INFINITY, 1);
        items[1] = new ItemStack(Material.GOLDEN_APPLE, 2);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        items[9] = new ItemStack(Material.ARROW, 1);
        return LoadedKit.of(new Kit("archer", "<#22C55E>Archer", "bow", false, Set.of("classic"), WinCondition.DEATH,
                1, rules(false, true, true, true, Duration.ZERO, Duration.ofMinutes(10), "default")), items);
    }

    private static LoadedKit classic() {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[HELMET] = unbreakable(new ItemStack(Material.IRON_HELMET));
        items[CHESTPLATE] = unbreakable(new ItemStack(Material.IRON_CHESTPLATE));
        items[LEGGINGS] = unbreakable(new ItemStack(Material.IRON_LEGGINGS));
        items[BOOTS] = unbreakable(new ItemStack(Material.IRON_BOOTS));
        items[0] = unbreakable(new ItemStack(Material.IRON_SWORD));
        items[1] = unbreakable(new ItemStack(Material.BOW));
        items[2] = unbreakable(new ItemStack(Material.FISHING_ROD));
        items[3] = new ItemStack(Material.GOLDEN_APPLE, 3);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        items[9] = new ItemStack(Material.ARROW, 16);
        return LoadedKit.of(new Kit("classic", "<#3B82F6>Classic", "iron_sword", false, Set.of("classic"),
                WinCondition.DEATH, 1, POT_RULES), items);
    }

    /** No armor, a sword, first to 100 hits wins; hits do no damage. */
    private static LoadedKit boxing() {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[0] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 1);
        return LoadedKit.of(new Kit("boxing", "<#FF7A45>Boxing", "diamond_sword", true, Set.of("classic"),
                WinCondition.HITS, 1, rules(false, false, true, false, Duration.ZERO, Duration.ofMinutes(5), "default")
                .withHitsToWin(100)), items);
    }

    /** Iron armor, a sword and an inventory full of mushroom stew that heals right away. */
    private static LoadedKit soup() {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[HELMET] = enchanted(Material.IRON_HELMET, Enchantment.PROTECTION, 1);
        items[CHESTPLATE] = enchanted(Material.IRON_CHESTPLATE, Enchantment.PROTECTION, 1);
        items[LEGGINGS] = enchanted(Material.IRON_LEGGINGS, Enchantment.PROTECTION, 1);
        items[BOOTS] = enchanted(Material.IRON_BOOTS, Enchantment.PROTECTION, 1);
        items[0] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 1);
        for (int slot = 1; slot < 36; slot++) {
            items[slot] = new ItemStack(Material.MUSHROOM_STEW);
        }
        return LoadedKit.of(new Kit("soup", "<#C2884A>Soup", "mushroom_stew", true, Set.of("classic"),
                WinCondition.DEATH, 1, rules(false, false, false, true, Duration.ZERO, Duration.ofMinutes(10), "default")
                .withSoup(true)), items);
    }

    /** Axe, shield and crossbow – the 1.9+ way of fighting. */
    private static LoadedKit axe() {
        ItemStack[] items = diamondArmor(2);
        items[0] = enchanted(Material.DIAMOND_AXE, Enchantment.SHARPNESS, 1);
        items[1] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 1);
        items[2] = unbreakable(new ItemStack(Material.CROSSBOW));
        items[3] = new ItemStack(Material.GOLDEN_APPLE, 6);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        items[9] = new ItemStack(Material.ARROW, 16);
        items[LoadedKit.OFF_HAND] = unbreakable(new ItemStack(Material.SHIELD));
        return LoadedKit.of(new Kit("axe", "<#94A3B8>Axe", "diamond_axe", true, Set.of("classic"),
                WinCondition.DEATH, 1, rules(false, true, true, true, Duration.ZERO, Duration.ofMinutes(10), "default")),
                items);
    }

    /** The mace with wind charges: jump high, hit hard. */
    private static LoadedKit mace() {
        ItemStack[] items = diamondArmor(3);
        items[BOOTS].addUnsafeEnchantment(Enchantment.FEATHER_FALLING, 4);
        items[0] = enchanted(Material.MACE, Enchantment.WIND_BURST, 1, Enchantment.DENSITY, 2);
        items[1] = new ItemStack(Material.WIND_CHARGE, 32);
        items[2] = enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 3);
        items[3] = new ItemStack(Material.GOLDEN_APPLE, 8);
        items[4] = new ItemStack(Material.ENDER_PEARL, 8);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        items[LoadedKit.OFF_HAND] = unbreakable(new ItemStack(Material.SHIELD));
        return LoadedKit.of(new Kit("mace", "<#8B5CF6>Mace", "mace", true, Set.of("build"),
                WinCondition.DEATH, 1, rules(false, true, true, true, Duration.ofSeconds(10), Duration.ofMinutes(10),
                "default")), items);
    }

    /** End crystals, respawn anchors and totems on full netherite. */
    private static LoadedKit crystal() {
        ItemStack[] items = netheriteArmor();
        items[LEGGINGS].addUnsafeEnchantment(Enchantment.BLAST_PROTECTION, 4);
        items[0] = enchanted(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5);
        items[1] = new ItemStack(Material.END_CRYSTAL, 64);
        items[2] = new ItemStack(Material.OBSIDIAN, 64);
        items[3] = new ItemStack(Material.RESPAWN_ANCHOR, 16);
        items[4] = new ItemStack(Material.GLOWSTONE, 64);
        items[5] = new ItemStack(Material.ENDER_PEARL, 16);
        items[6] = new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 8);
        items[7] = new ItemStack(Material.GOLDEN_APPLE, 32);
        items[8] = new ItemStack(Material.TOTEM_OF_UNDYING);
        for (int slot : new int[] {9, 10, 11, 12}) {
            items[slot] = new ItemStack(Material.TOTEM_OF_UNDYING);
        }
        items[13] = new ItemStack(Material.OBSIDIAN, 64);
        items[14] = new ItemStack(Material.END_CRYSTAL, 64);
        items[LoadedKit.OFF_HAND] = new ItemStack(Material.TOTEM_OF_UNDYING);
        return LoadedKit.of(new Kit("crystal", "<#EC4899>Crystal", "end_crystal", true, Set.of("build"),
                WinCondition.DEATH, 1, rules(true, true, true, true, Duration.ofSeconds(10), Duration.ofMinutes(10),
                "default")), items);
    }

    /** A shovel on a floor of snow: break the snow under your opponent. */
    private static LoadedKit spleef() {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[0] = enchanted(Material.DIAMOND_SHOVEL, Enchantment.EFFICIENCY, 5);
        return LoadedKit.of(new Kit("spleef", "<#7DD3FC>Spleef", "diamond_shovel", true, Set.of("spleef"),
                WinCondition.FALL, 1, rules(true, false, true, false, Duration.ZERO, Duration.ofMinutes(5), "default")
                .withSpleef(true)),
                items);
    }

    /** Full netherite like on a survival server: sword, axe, shield, totems, pearls. */
    private static LoadedKit vanilla() {
        ItemStack[] items = netheriteArmor();
        items[0] = enchanted(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5);
        items[1] = enchanted(Material.NETHERITE_AXE, Enchantment.SHARPNESS, 5);
        items[2] = new ItemStack(Material.ENDER_PEARL, 16);
        items[3] = new ItemStack(Material.GOLDEN_APPLE, 16);
        items[4] = new ItemStack(Material.TOTEM_OF_UNDYING);
        items[5] = unbreakable(new ItemStack(Material.CROSSBOW));
        items[6] = potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING);
        items[7] = potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING);
        items[8] = new ItemStack(Material.COOKED_BEEF, 64);
        items[9] = new ItemStack(Material.ARROW, 32);
        items[10] = new ItemStack(Material.TOTEM_OF_UNDYING);
        items[LoadedKit.OFF_HAND] = unbreakable(new ItemStack(Material.SHIELD));
        return LoadedKit.of(new Kit("vanilla", "<#A3A3A3>Vanilla", "netherite_chestplate", true, Set.of("classic"),
                WinCondition.DEATH, 1, rules(false, true, true, true, Duration.ofSeconds(10), Duration.ofMinutes(10),
                "default")), items);
    }

    /** Unbreakable netherite armor with Protection IV. */
    private static ItemStack[] netheriteArmor() {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[HELMET] = enchanted(Material.NETHERITE_HELMET, Enchantment.PROTECTION, 4);
        items[CHESTPLATE] = enchanted(Material.NETHERITE_CHESTPLATE, Enchantment.PROTECTION, 4);
        items[LEGGINGS] = enchanted(Material.NETHERITE_LEGGINGS, Enchantment.PROTECTION, 4);
        items[BOOTS] = enchanted(Material.NETHERITE_BOOTS, Enchantment.PROTECTION, 4);
        return items;
    }

    /** Unbreakable diamond armor with the given protection level, in the armor slots of a fresh kit. */
    private static ItemStack[] diamondArmor(int protection) {
        ItemStack[] items = new ItemStack[LoadedKit.SIZE];
        items[HELMET] = enchanted(Material.DIAMOND_HELMET, Enchantment.PROTECTION, protection);
        items[CHESTPLATE] = enchanted(Material.DIAMOND_CHESTPLATE, Enchantment.PROTECTION, protection);
        items[LEGGINGS] = enchanted(Material.DIAMOND_LEGGINGS, Enchantment.PROTECTION, protection);
        items[BOOTS] = enchanted(Material.DIAMOND_BOOTS, Enchantment.PROTECTION, protection);
        return items;
    }

    /** An unbreakable item with enchantments given as (enchantment, level) pairs. */
    private static ItemStack enchanted(Material material, Object... enchantments) {
        ItemStack item = unbreakable(new ItemStack(material));
        for (int i = 0; i < enchantments.length; i += 2) {
            item.addUnsafeEnchantment((Enchantment) enchantments[i], (Integer) enchantments[i + 1]);
        }
        return item;
    }

    private static ItemStack unbreakable(ItemStack item) {
        item.editMeta(meta -> meta.setUnbreakable(true));
        return item;
    }

    private static ItemStack potion(Material material, PotionType type) {
        ItemStack item = new ItemStack(material);
        item.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(type));
        return item;
    }
}
