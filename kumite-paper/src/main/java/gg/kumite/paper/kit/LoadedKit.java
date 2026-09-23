package gg.kumite.paper.kit;

import gg.kumite.core.kit.Kit;
import gg.kumite.core.kit.KitLayout;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * A kit with its items, in {@code PlayerInventory#getContents()} order: 0-35 storage (0-8 hotbar), 36-39 armor
 * (boots, leggings, chestplate, helmet), 40 off-hand. Empty slots are {@code null}. Immutable: accessors return copies.
 *
 * @param kit      settings
 * @param contents the 41 items (never exposed directly)
 * @param bytes    serialized items as stored on disk
 * @param revision content hash; layouts saved for another revision are ignored
 */
public record LoadedKit(Kit kit, ItemStack[] contents, byte[] bytes, String revision) {

    public static final int SIZE = 41;
    public static final int ARMOR_START = 36;
    public static final int OFF_HAND = 40;

    public LoadedKit {
        if (contents.length != SIZE) {
            throw new IllegalArgumentException("A kit has " + SIZE + " slots");
        }
        contents = copy(contents);
    }

    /** Builds a kit from items, normalizing empty stacks and computing the revision. */
    public static LoadedKit of(Kit kit, ItemStack[] items) {
        ItemStack[] normalized = new ItemStack[SIZE];
        for (int i = 0; i < SIZE && i < items.length; i++) {
            normalized[i] = items[i] == null || items[i].isEmpty() ? null : items[i].clone();
        }
        ItemStack[] serializable = Arrays.stream(normalized)
                .map(item -> item == null ? ItemStack.empty() : item)
                .toArray(ItemStack[]::new);
        byte[] bytes = ItemStack.serializeItemsAsBytes(serializable);
        return new LoadedKit(kit, normalized, bytes, revision(bytes));
    }

    /** Restores a kit from stored bytes. */
    public static LoadedKit fromBytes(Kit kit, byte[] bytes) {
        ItemStack[] items = ItemStack.deserializeItemsFromBytes(bytes);
        ItemStack[] normalized = new ItemStack[SIZE];
        for (int i = 0; i < SIZE && i < items.length; i++) {
            normalized[i] = items[i] == null || items[i].isEmpty() ? null : items[i];
        }
        return new LoadedKit(kit, normalized, bytes.clone(), revision(bytes));
    }

    public LoadedKit withKit(Kit kit) {
        return new LoadedKit(kit, contents, bytes, revision);
    }

    @Override
    public ItemStack[] contents() {
        return copy(contents);
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    public String id() {
        return kit.id();
    }

    public boolean isEmpty() {
        return Arrays.stream(contents).allMatch(item -> item == null);
    }

    /** The 36 storage slots, {@code null} for empty (copies). */
    public List<ItemStack> storage() {
        List<ItemStack> storage = new ArrayList<>(KitLayout.STORAGE_SLOTS);
        for (int i = 0; i < KitLayout.STORAGE_SLOTS; i++) {
            storage.add(contents[i] == null ? null : contents[i].clone());
        }
        return storage;
    }

    /** All 41 slots with the storage part arranged by a player's layout. */
    public ItemStack[] arranged(KitLayout layout) {
        ItemStack[] result = contents();
        List<ItemStack> storage = layout.arrange(storage());
        for (int i = 0; i < KitLayout.STORAGE_SLOTS; i++) {
            result[i] = storage.get(i);
        }
        return result;
    }

    /** The menu icon. */
    public ItemStack icon() {
        Material material = Material.matchMaterial(kit.icon());
        return new ItemStack(material != null && material.isItem() && !material.isAir() ? material : Material.IRON_SWORD);
    }

    private static ItemStack[] copy(ItemStack[] items) {
        return Arrays.stream(items).map(item -> item == null ? null : item.clone()).toArray(ItemStack[]::new);
    }

    private static String revision(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes), 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LoadedKit loaded && kit.equals(loaded.kit) && revision.equals(loaded.revision);
    }

    @Override
    public int hashCode() {
        return 31 * kit.hashCode() + revision.hashCode();
    }

    @Override
    public String toString() {
        return "LoadedKit[" + kit.id() + "@" + revision + "]";
    }
}
