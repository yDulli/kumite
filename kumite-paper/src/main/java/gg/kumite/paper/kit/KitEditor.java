package gg.kumite.paper.kit;

import static gg.kumite.paper.message.MessageService.formatted;

import gg.kumite.core.kit.KitLayout;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * The kit editor: the player gets the kit's items in their own inventory, arranges them freely and saves the
 * arrangement as their layout. Only the kit's own items can be moved, so a layout can never duplicate items.
 */
public final class KitEditor {

    private final KitService kits;
    private final KitLayoutService layouts;
    private final PlayerStateService states;
    private final MessageService messages;
    private final KumiteLogger log;

    public KitEditor(KitService kits, KitLayoutService layouts, PlayerStateService states, MessageService messages,
                     KumiteLogger log) {
        this.kits = kits;
        this.layouts = layouts;
        this.states = states;
        this.messages = messages;
        this.log = log;
    }

    /** Opens the kit selection. */
    public void openSelection(Player player) {
        List<LoadedKit> all = List.copyOf(kits.kits());
        if (all.isEmpty()) {
            messages.send(player, Message.KIT_SELECT_EMPTY);
            return;
        }
        new KitMenus.Select(all, messages, layouts, player, kit -> open(player, kit),
                kit -> preview(player, kit, () -> openSelection(player))).open(player);
    }

    /** Shows a kit read-only, arranged the way the player would get it. */
    public void preview(Player player, LoadedKit kit, Runnable back) {
        ItemStack[] items = layouts.layout(player.getUniqueId(), kit).map(kit::arranged).orElseGet(kit::contents);
        new KitMenus.Preview(kit, items, messages, back).open(player);
    }

    /** Starts editing a kit. */
    public void open(Player player, LoadedKit kit) {
        if (!states.begin(player, Activity.KIT_EDITOR)) {
            messages.send(player, Message.GENERAL_BUSY);
            return;
        }
        if (layouts.isOutdated(player.getUniqueId(), kit)) {
            messages.send(player, Message.KIT_EDITOR_OUTDATED, formatted("kit", kit.kit().displayName()));
        }
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        player.setItemOnCursor(null);
        KitLayout layout = layouts.layout(player.getUniqueId(), kit).orElseGet(KitLayout::identity);
        fillStorage(inventory, layout.arrange(kit.storage()));
        new EditorMenu(player, kit).open(player);
        messages.send(player, Message.KIT_EDITOR_OPENED, formatted("kit", kit.kit().displayName()));
    }

    private static void fillStorage(PlayerInventory inventory, List<ItemStack> storage) {
        for (int slot = 0; slot < KitLayout.STORAGE_SLOTS; slot++) {
            ItemStack item = storage.get(slot);
            inventory.setItem(slot, item == null ? null : item.clone());
        }
    }

    /** The menu on top of the player's inventory: armor and off-hand for reference, plus the controls. */
    private final class EditorMenu extends Menu {

        private final Player player;
        private final LoadedKit kit;
        private boolean finished;

        EditorMenu(Player player, LoadedKit kit) {
            super(3, messages.render(Message.KIT_EDITOR_TITLE, formatted("kit", kit.kit().displayName())));
            this.player = player;
            this.kit = kit;
        }

        @Override
        protected void render() {
            clear();
            ItemStack[] contents = kit.contents();
            int[] armorSlots = {39, 38, 37, 36};
            for (int i = 0; i < armorSlots.length; i++) {
                ItemStack piece = contents[armorSlots[i]];
                if (piece != null) {
                    item(i, piece);
                }
            }
            if (contents[LoadedKit.OFF_HAND] != null) {
                item(4, contents[LoadedKit.OFF_HAND]);
            }
            item(8, Items.of(Material.BOOK)
                    .text(messages.lines(Message.KIT_EDITOR_INFO_ICON, formatted("kit", kit.kit().displayName())))
                    .build());
            button(20, Items.of(Material.LIME_CONCRETE).text(messages.lines(Message.KIT_EDITOR_SAVE_ICON)).build(),
                    click -> save());
            button(22, Items.of(Material.YELLOW_CONCRETE).text(messages.lines(Message.KIT_EDITOR_RESET_ICON)).build(),
                    click -> reset());
            button(24, Items.of(Material.RED_CONCRETE).text(messages.lines(Message.KIT_EDITOR_CANCEL_ICON)).build(),
                    click -> finish(Message.KIT_EDITOR_CANCELLED));
        }

        @Override
        protected boolean allowsOwnInventory() {
            return true;
        }

        @Override
        protected void onClose(Player closer, InventoryCloseEvent.Reason reason) {
            // Quits and shutdowns are handled by the PlayerStateService (it restores without teleporting).
            if (!finished && reason != InventoryCloseEvent.Reason.DISCONNECT) {
                finish(Message.KIT_EDITOR_CANCELLED);
            }
        }

        private void save() {
            ItemStack cursor = player.getItemOnCursor();
            if (!cursor.isEmpty()) {
                // An item held on the cursor would otherwise be lost; put it into the first free slot.
                player.setItemOnCursor(null);
                player.getInventory().addItem(cursor);
            }
            List<ItemStack> arranged = new ArrayList<>(Arrays.asList(
                    Arrays.copyOf(player.getInventory().getStorageContents(), KitLayout.STORAGE_SLOTS)));
            arranged.replaceAll(item -> item == null || item.isEmpty() ? null : item);
            Optional<KitLayout> layout = KitLayout.solve(kit.storage(), arranged, KitEditor::sameStack);
            if (layout.isEmpty()) {
                messages.send(player, Message.KIT_EDITOR_INVALID);
                fillStorage(player.getInventory(), layouts.layout(player.getUniqueId(), kit)
                        .orElseGet(KitLayout::identity).arrange(kit.storage()));
                return;
            }
            layouts.save(player, kit, layout.get()).exceptionally(error -> {
                log.error("Could not save the kit layout of " + player.getName() + ": " + error.getMessage());
                return null;
            });
            finish(Message.KIT_EDITOR_SAVED);
        }

        private void reset() {
            fillStorage(player.getInventory(), kit.storage());
            messages.send(player, Message.KIT_EDITOR_RESET, formatted("kit", kit.kit().displayName()));
        }

        private void finish(Message message) {
            if (finished) {
                return;
            }
            finished = true;
            states.end(player, Activity.KIT_EDITOR);
            messages.send(player, message, formatted("kit", kit.kit().displayName()));
        }
    }

    /** Two stacks are interchangeable if they are the same item with the same amount. */
    static boolean sameStack(ItemStack a, ItemStack b) {
        return Objects.equals(a, b) || (a != null && b != null && a.getAmount() == b.getAmount() && a.isSimilar(b));
    }
}
