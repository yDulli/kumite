package gg.kumite.paper.menu;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * A chest menu. Every click in it is cancelled; buttons react to clicks. Subclasses fill it in {@link #render()}
 * and can call it again to refresh.
 */
public abstract class Menu implements InventoryHolder {

    private static final Sound CLICK = Sound.sound(Key.key("ui.button.click"), Sound.Source.MASTER, 0.4f, 1.6f);

    /** A click on a button. */
    public record Click(Player player, ClickType type) {

        public boolean isRight() {
            return type.isRightClick();
        }

        public boolean isShift() {
            return type.isShiftClick();
        }
    }

    private final int size;
    private final Component title;
    private final Map<Integer, Consumer<Click>> buttons = new HashMap<>();
    private Inventory inventory;

    protected Menu(int rows, Component title) {
        this.size = rows * 9;
        this.title = title;
    }

    /** Fills the inventory. Called before opening; call again after changes. */
    protected abstract void render();

    public final void open(Player player) {
        render();
        player.openInventory(getInventory());
    }

    /** Places a button. */
    protected final void button(int slot, ItemStack icon, Consumer<Click> action) {
        getInventory().setItem(slot, icon);
        buttons.put(slot, action);
    }

    /** Places a decoration without action. */
    protected final void item(int slot, ItemStack icon) {
        getInventory().setItem(slot, icon);
        buttons.remove(slot);
    }

    protected final void clear() {
        getInventory().clear();
        buttons.clear();
    }

    /** Fills every empty slot with the layout's filler item (call at the end of {@link #render()}). */
    protected final void fill(MenuLayout layout) {
        if (layout.filler() == null || !layout.filler().isItem()) {
            return;
        }
        ItemStack filler = Items.of(layout.filler()).name(Component.space()).build();
        filler.editMeta(meta -> meta.setHideTooltip(true));
        Inventory inventory = getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack current = inventory.getItem(slot);
            if (current == null || current.isEmpty()) {
                inventory.setItem(slot, filler);
            }
        }
    }

    /** Places a button if the layout gives it a slot inside the menu. */
    protected final void button(MenuLayout layout, String name, int fallback, ItemStack icon, Consumer<Click> action) {
        int slot = layout.slot(name, fallback);
        if (slot >= 0 && slot < size) {
            button(slot, icon, action);
        }
    }

    /** Places a decoration if the layout gives it a slot inside the menu. */
    protected final void item(MenuLayout layout, String name, int fallback, ItemStack icon) {
        int slot = layout.slot(name, fallback);
        if (slot >= 0 && slot < size) {
            item(slot, icon);
        }
    }

    /** Number of slots. */
    protected final int size() {
        return size;
    }

    /** Whether the player may move items inside their own inventory while this menu is open. */
    protected boolean allowsOwnInventory() {
        return false;
    }

    /** Called for a click on a slot of this menu that holds no button. */
    protected void onBlankClick(Player player) {
    }

    /** Called when the menu was closed (also when the player quits, reason {@code DISCONNECT}). */
    protected void onClose(Player player, InventoryCloseEvent.Reason reason) {
    }

    @Override
    public final Inventory getInventory() {
        if (inventory == null) {
            inventory = Bukkit.createInventory(this, size, title);
        }
        return inventory;
    }

    final void handleClick(InventoryClickEvent event) {
        boolean top = event.getClickedInventory() == getInventory();
        if (!top && allowsOwnInventory() && isSafeOwnInventoryClick(event)) {
            return;
        }
        event.setCancelled(true);
        if (!top) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Consumer<Click> action = buttons.get(event.getSlot());
        if (action != null) {
            player.playSound(CLICK);
            action.accept(new Click(player, event.getClick()));
        } else {
            onBlankClick(player);
        }
    }

    final void handleDrag(InventoryDragEvent event) {
        int topSize = size;
        boolean touchesTop = event.getRawSlots().stream().anyMatch(slot -> slot < topSize);
        if (touchesTop || !allowsOwnInventory()) {
            event.setCancelled(true);
        }
    }

    /** Moving items within the own inventory only: no shift-moves into the menu, no dropping, no off-hand swap. */
    private static boolean isSafeOwnInventoryClick(InventoryClickEvent event) {
        return switch (event.getAction()) {
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME, PLACE_ALL, PLACE_ONE, PLACE_SOME,
                 SWAP_WITH_CURSOR, HOTBAR_SWAP, NOTHING -> event.getClick() != ClickType.SWAP_OFFHAND;
            default -> false;
        };
    }
}
