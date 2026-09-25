package gg.kumite.paper.kit;

import gg.kumite.core.kit.KitLayout;
import gg.kumite.core.kit.KitRoom;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.bukkit.inventory.ItemStack;

/**
 * Connects Paper items to the platform-free {@link KitRoom} rules: an item's identity is a hash of the item
 * without its amount, so two stacks of the same item match however many they hold.
 */
public final class KitRooms {

    private KitRooms() {
    }

    /** The rules of a kit's room: its own storage items plus the pool. */
    public static KitRoom rules(LoadedKit kit, List<ItemStack> pool) {
        Set<String> poolIdentities = new HashSet<>();
        for (ItemStack item : pool) {
            poolIdentities.add(identity(item));
        }
        return new KitRoom(stacks(kit.storage().toArray(ItemStack[]::new)), poolIdentities);
    }

    /** Whether the 36 storage slots only hold what the kit room allows. */
    public static boolean allows(LoadedKit kit, List<ItemStack> pool, ItemStack[] storage) {
        return rules(kit, pool).allows(stacks(storage));
    }

    /** The kit's 41 slots with the storage part replaced (armor and off-hand always come from the kit). */
    public static ItemStack[] withStorage(LoadedKit kit, ItemStack[] storage) {
        ItemStack[] result = kit.contents();
        for (int slot = 0; slot < KitLayout.STORAGE_SLOTS; slot++) {
            ItemStack item = slot < storage.length ? storage[slot] : null;
            result[slot] = item == null || item.isEmpty() ? null : item.clone();
        }
        return result;
    }

    static List<KitRoom.Stack> stacks(ItemStack[] items) {
        List<KitRoom.Stack> stacks = new ArrayList<>();
        for (ItemStack item : items) {
            if (item != null && !item.isEmpty()) {
                stacks.add(new KitRoom.Stack(identity(item), item.getAmount()));
            }
        }
        return stacks;
    }

    /** What the item is, regardless of its amount. */
    static String identity(ItemStack item) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(item.asOne().serializeAsBytes());
            return HexFormat.of().formatHex(Arrays.copyOf(hash, 12));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
