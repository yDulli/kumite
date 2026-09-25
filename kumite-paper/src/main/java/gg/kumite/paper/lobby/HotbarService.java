package gg.kumite.paper.lobby;

import gg.kumite.paper.config.HotbarSettings;
import gg.kumite.paper.config.HotbarSettings.State;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.message.MessageService;
import java.util.Optional;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/**
 * The hotbar items of hotbar.yml: handed out per state (lobby, queue, spectator), recognized by a tag, and
 * running their command when used.
 */
public final class HotbarService {

    private static final NamespacedKey KEY = new NamespacedKey("kumite", "hotbar");

    private final Supplier<HotbarSettings> settings;
    private final MessageService messages;

    public HotbarService(Supplier<HotbarSettings> settings, MessageService messages) {
        this.settings = settings;
        this.messages = messages;
    }

    /** Replaces the player's hotbar with the items of a state (other slots stay as they are). */
    public void give(Player player, State state) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            if (isHotbarItem(inventory.getItem(slot))) {
                inventory.setItem(slot, null);
            }
        }
        for (HotbarSettings.Item item : settings.get().items(state)) {
            inventory.setItem(item.slot(), icon(player, state, item));
        }
        player.updateInventory();
    }

    private ItemStack icon(Player player, State state, HotbarSettings.Item item) {
        Items builder = item.material() == Material.PLAYER_HEAD
                ? Items.head(player.getUniqueId(), player.getName())
                : Items.of(item.material().isItem() ? item.material() : Material.BARRIER);
        ItemStack icon = builder.text(messages.lines("hotbar." + state.id() + "." + item.id(), item.id())).build();
        icon.editMeta(meta -> meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING,
                state.id() + ":" + item.id()));
        return icon;
    }

    /** Whether an item is one of Kumite's hotbar items (they never become part of a kit). */
    public static boolean isHotbarItem(ItemStack item) {
        return item != null && !item.isEmpty() && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(KEY, PersistentDataType.STRING);
    }

    /** The configured item behind a hotbar item. */
    public Optional<HotbarSettings.Item> item(ItemStack stack) {
        if (!isHotbarItem(stack)) {
            return Optional.empty();
        }
        String tag = stack.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        int colon = tag.indexOf(':');
        if (colon < 0) {
            return Optional.empty();
        }
        String stateId = tag.substring(0, colon);
        String id = tag.substring(colon + 1);
        for (State state : State.values()) {
            if (state.id().equals(stateId)) {
                return settings.get().items(state).stream().filter(item -> item.id().equals(id)).findFirst();
            }
        }
        return Optional.empty();
    }

    /** Runs the command of a hotbar item. */
    public boolean use(Player player, ItemStack stack) {
        Optional<HotbarSettings.Item> item = item(stack);
        item.ifPresent(found -> player.performCommand(found.command()));
        return item.isPresent();
    }
}
