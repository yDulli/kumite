package gg.kumite.paper.kit;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

/**
 * Armor trims as pure cosmetics: a player picks a pattern and a material per kit, stored as
 * {@code pattern|material} with minimal keys (e.g. {@code silence|gold}, {@code mypack:fancy|gold}). Everything is
 * read from the server's registries, so data-pack trims work too.
 */
public final class Trims {

    private static final String SEPARATOR = "|";

    private Trims() {
    }

    public static List<NamespacedKey> patterns() {
        return keys(patternRegistry());
    }

    public static List<NamespacedKey> materials() {
        return keys(materialRegistry());
    }

    public static String encode(NamespacedKey pattern, NamespacedKey material) {
        return pattern.asMinimalString() + SEPARATOR + material.asMinimalString();
    }

    /** The pattern part of a stored trim, or {@code null}. */
    public static NamespacedKey pattern(String trim) {
        return part(trim, 0);
    }

    /** The material part of a stored trim, or {@code null}. */
    public static NamespacedKey material(String trim) {
        return part(trim, 1);
    }

    /** The trim, if both parts exist on this server. */
    public static Optional<ArmorTrim> resolve(String trim) {
        NamespacedKey pattern = pattern(trim);
        NamespacedKey material = material(trim);
        if (pattern == null || material == null) {
            return Optional.empty();
        }
        TrimPattern trimPattern = patternRegistry().get(pattern);
        TrimMaterial trimMaterial = materialRegistry().get(material);
        return trimPattern == null || trimMaterial == null
                ? Optional.empty()
                : Optional.of(new ArmorTrim(trimMaterial, trimPattern));
    }

    /** Puts the trim on every armor piece of a kit's 41 slots (replacing trims the kit itself has). */
    public static void apply(ItemStack[] items, String trim) {
        Optional<ArmorTrim> resolved = trim == null ? Optional.empty() : resolve(trim);
        if (resolved.isEmpty()) {
            return;
        }
        for (int slot = LoadedKit.ARMOR_START; slot < LoadedKit.OFF_HAND && slot < items.length; slot++) {
            ItemStack item = items[slot];
            if (item != null && item.getItemMeta() instanceof ArmorMeta) {
                item.editMeta(ArmorMeta.class, meta -> meta.setTrim(resolved.get()));
            }
        }
    }

    /** Whether the kit has armor that can show a trim. */
    public static boolean hasTrimmableArmor(LoadedKit kit) {
        ItemStack[] items = kit.contents();
        for (int slot = LoadedKit.ARMOR_START; slot < LoadedKit.OFF_HAND; slot++) {
            if (items[slot] != null && items[slot].getItemMeta() instanceof ArmorMeta) {
                return true;
            }
        }
        return false;
    }

    public static Component patternName(NamespacedKey key) {
        return Component.translatable("trim_pattern." + key.getNamespace() + "." + key.getKey(), key.getKey());
    }

    public static Component materialName(NamespacedKey key) {
        return Component.translatable("trim_material." + key.getNamespace() + "." + key.getKey(), key.getKey());
    }

    /** The smithing template of a pattern (vanilla patterns only). */
    public static Material patternIcon(NamespacedKey key) {
        Material template = Material.matchMaterial(key.getKey() + "_armor_trim_smithing_template");
        return template != null && template.isItem() ? template : Material.PAPER;
    }

    /** The ingredient of a material (e.g. gold → gold ingot, lapis → lapis lazuli). */
    public static Material materialIcon(NamespacedKey key) {
        for (String candidate : List.of(key.getKey() + "_ingot", key.getKey(), key.getKey() + "_shard",
                key.getKey() + "_brick", key.getKey() + "_lazuli")) {
            Material material = Material.matchMaterial(candidate);
            if (material != null && material.isItem() && !material.isAir()) {
                return material;
            }
        }
        return Material.PAPER;
    }

    private static NamespacedKey part(String trim, int index) {
        if (trim == null) {
            return null;
        }
        String[] parts = trim.split("\\" + SEPARATOR, -1);
        return parts.length == 2 ? NamespacedKey.fromString(parts[index]) : null;
    }

    private static <T extends Keyed> List<NamespacedKey> keys(Registry<T> registry) {
        return registry.stream().map(registry::getKey).filter(key -> key != null)
                .sorted(Comparator.comparing(NamespacedKey::getNamespace).thenComparing(NamespacedKey::getKey))
                .toList();
    }

    private static Registry<TrimPattern> patternRegistry() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_PATTERN);
    }

    private static Registry<TrimMaterial> materialRegistry() {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.TRIM_MATERIAL);
    }
}
