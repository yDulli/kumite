package gg.kumite.paper.menu;

import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
 *
 * <p>Every click gets feedback: the click sound by default, or what the button reports through {@link Click} –
 * a sound for success, errors, toggles or navigation, a short glow of the clicked item, or a barrier that shows
 * why something didn't work.
 */
public abstract class Menu implements InventoryHolder {

    /** Ticks the clicked item glows after {@link Click#pulse()}. */
    private static final long PULSE_TICKS = 6;
    /** Ticks a {@link Click#deny} barrier stays before the icon comes back. */
    private static final long DENY_TICKS = 30;

    /** Shared services for click feedback, set by the {@link MenuListener}. */
    record FeedbackContext(PaperScheduler scheduler, MenuSounds sounds) {
    }

    /** A click on a button, with ways to answer it. */
    public static final class Click {

        private final Player player;
        private final ClickType type;
        private final Menu menu;
        private final int slot;
        private final FeedbackContext context;
        private boolean answered;

        Click(Player player, ClickType type, Menu menu, int slot, FeedbackContext context) {
            this.player = player;
            this.type = type;
            this.menu = menu;
            this.slot = slot;
            this.context = context;
        }

        public Player player() {
            return player;
        }

        public ClickType type() {
            return type;
        }

        public boolean isRight() {
            return type.isRightClick();
        }

        public boolean isShift() {
            return type.isShiftClick();
        }

        /** Plays the sound of what the click did (instead of the plain click sound). */
        public void feedback(Feedback feedback) {
            answered = true;
            Sound sound = context.sounds().sound(feedback);
            if (sound != null) {
                player.playSound(sound);
            }
        }

        /** No menu sound: the action sends a message with its own sound. */
        public void quiet() {
            answered = true;
        }

        /** Lets the clicked item glow for a moment (or stop glowing, if it already does). */
        public void pulse() {
            ItemStack current = menu.getInventory().getItem(slot);
            if (current == null || current.isEmpty()) {
                return;
            }
            ItemStack glowing = current.clone();
            boolean glows = current.hasItemMeta() && current.getItemMeta().hasEnchantmentGlintOverride()
                    && current.getItemMeta().getEnchantmentGlintOverride();
            glowing.editMeta(meta -> meta.setEnchantmentGlintOverride(!glows));
            menu.getInventory().setItem(slot, glowing);
            restoreLater(glowing, current, PULSE_TICKS);
        }

        /** Shows a barrier with the reason in place of the clicked item for a moment, with the error sound. */
        public void deny(List<Component> reason) {
            feedback(Feedback.ERROR);
            ItemStack current = menu.getInventory().getItem(slot);
            ItemStack barrier = Items.of(Material.BARRIER).text(reason).build();
            menu.getInventory().setItem(slot, barrier);
            restoreLater(barrier, current, DENY_TICKS);
        }

        private void restoreLater(ItemStack shown, ItemStack original, long ticks) {
            context.scheduler().runForEntityLater(player, () -> {
                // Only if nothing else changed the slot meanwhile (e.g. the menu was rendered again).
                if (shown.equals(menu.getInventory().getItem(slot))) {
                    menu.getInventory().setItem(slot, original);
                }
            }, null, ticks);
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

    /**
     * Fills the empty slots: the outer frame with the layout's border item, the rest with its filler item (call at the
     * end of {@link #render()}).
     */
    protected final void fill(MenuLayout layout) {
        ItemStack border = decoration(layout.border());
        ItemStack filler = decoration(layout.filler());
        if (border == null && filler == null) {
            return;
        }
        Inventory inventory = getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack current = inventory.getItem(slot);
            if (current == null || current.isEmpty()) {
                ItemStack decoration = border != null && MenuLayout.isFrame(slot, inventory.getSize()) ? border : filler;
                if (decoration != null) {
                    inventory.setItem(slot, decoration);
                }
            }
        }
    }

    /** A decoration item without tooltip, or {@code null} if the material is not an item. */
    private static ItemStack decoration(Material material) {
        if (material == null || !material.isItem()) {
            return null;
        }
        ItemStack item = Items.of(material).name(Component.space()).build();
        item.editMeta(meta -> meta.setHideTooltip(true));
        return item;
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

    final void handleClick(InventoryClickEvent event, FeedbackContext feedback) {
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
            Click click = new Click(player, event.getClick(), this, event.getSlot(), feedback);
            action.accept(click);
            if (!click.answered) {
                click.feedback(Feedback.CLICK);
            }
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
