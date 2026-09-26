package gg.kumite.paper.kit;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;

import gg.kumite.core.kit.KitLayout;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.player.SettingsService;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * The kit editor: the player gets the kit's items in their own inventory, arranges them freely and saves the
 * arrangement as their layout. Only the kit's own items can be moved, so a layout can never duplicate items.
 * Kits with the kit-room rule additionally let the player take extra items from the kit's pool and throw away
 * kit items. From the editor the player also picks their armor trim for the kit.
 */
public final class KitEditor {

    private final KitService kits;
    private final KitLayoutService layouts;
    private final Loadouts loadouts;
    private final SettingsService settings;
    private final PlayerStateService states;
    private final MessageService messages;
    private final MenuLayouts menus;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;

    public KitEditor(KitService kits, KitLayoutService layouts, Loadouts loadouts, SettingsService settings,
                     PlayerStateService states, MessageService messages, MenuLayouts menus, PaperScheduler scheduler,
                     KumiteLogger log) {
        this.kits = kits;
        this.layouts = layouts;
        this.loadouts = loadouts;
        this.settings = settings;
        this.states = states;
        this.messages = messages;
        this.menus = menus;
        this.scheduler = scheduler;
        this.log = log;
    }

    /** Opens the kit selection. */
    public void openSelection(Player player) {
        List<LoadedKit> all = List.copyOf(kits.kits());
        if (all.isEmpty()) {
            messages.send(player, Message.KIT_SELECT_EMPTY);
            return;
        }
        new KitMenus.Select(all, messages, menus.get("kit-editor"), layouts, player, kit -> open(player, kit),
                kit -> preview(player, kit, () -> openSelection(player))).open(player);
    }

    /** Shows a kit read-only, arranged the way the player would get it. */
    public void preview(Player player, LoadedKit kit, Runnable back) {
        new KitMenus.Preview(kit, loadouts.items(player.getUniqueId(), kit), messages, back).open(player);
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
        player.getInventory().clear();
        player.setItemOnCursor(null);
        Session session = new Session(player, kit);
        session.fillSaved();
        session.editor.open(player);
        messages.send(player, Message.KIT_EDITOR_OPENED, formatted("kit", kit.kit().displayName()));
    }

    private static void fillStorage(PlayerInventory inventory, List<ItemStack> storage) {
        for (int slot = 0; slot < KitLayout.STORAGE_SLOTS; slot++) {
            ItemStack item = slot < storage.size() ? storage.get(slot) : null;
            inventory.setItem(slot, item == null ? null : item.clone());
        }
    }

    /** One editing session: the editor menu and the menus opened from it. */
    private final class Session {

        private final Player player;
        private final LoadedKit kit;
        private final boolean room;
        private final EditorMenu editor;
        private boolean finished;
        /** Set while Kumite itself switches between the session's menus. */
        private boolean navigating;

        Session(Player player, LoadedKit kit) {
            this.player = player;
            this.kit = kit;
            this.room = kit.kit().kitRoom() && !kits.room(kit.id()).isEmpty();
            this.editor = new EditorMenu(this);
        }

        /** The player's saved arrangement in the inventory. */
        void fillSaved() {
            ItemStack[] items = layouts.itemsFor(player.getUniqueId(), kit, kits.room(kit.id()));
            fillStorage(player.getInventory(), Arrays.asList(items).subList(0, KitLayout.STORAGE_SLOTS));
        }

        void show(Menu menu) {
            navigating = true;
            try {
                menu.open(player);
            } finally {
                navigating = false;
            }
        }

        /**
         * A menu of this session was closed. Switching menus is fine; closing a sub-menu goes back to the editor;
         * anything else (closing the editor, another plugin opening an inventory) ends the session without saving.
         */
        void closed(Menu menu, InventoryCloseEvent.Reason reason) {
            // Quits and shutdowns are handled by the PlayerStateService (it restores without teleporting).
            if (finished || reason == InventoryCloseEvent.Reason.DISCONNECT) {
                return;
            }
            // The server would drop a cursor item that no longer fits; kit items must never leave the editor.
            returnCursor();
            if (navigating) {
                return;
            }
            if (menu != editor && reason != InventoryCloseEvent.Reason.OPEN_NEW) {
                scheduler.runForEntity(player, () -> {
                    if (finished) {
                        return;
                    }
                    // Nothing open (only the own inventory): back to the editor; something else opened meanwhile: end.
                    if (player.getOpenInventory().getType() == InventoryType.CRAFTING) {
                        show(editor);
                    } else if (!(player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu)) {
                        finish(Message.KIT_EDITOR_CANCELLED);
                    }
                }, null);
                return;
            }
            finish(Message.KIT_EDITOR_CANCELLED);
        }

        void save() {
            returnCursor();
            ItemStack[] storage = Arrays.copyOf(player.getInventory().getStorageContents(), KitLayout.STORAGE_SLOTS);
            if (room) {
                saveRoom(storage);
                return;
            }
            List<ItemStack> arranged = new ArrayList<>(Arrays.asList(storage));
            arranged.replaceAll(item -> item == null || item.isEmpty() ? null : item);
            Optional<KitLayout> layout = KitLayout.solve(kit.storage(), arranged, KitEditor::sameStack);
            if (layout.isEmpty()) {
                messages.send(player, Message.KIT_EDITOR_INVALID);
                fillSaved();
                return;
            }
            layouts.save(player, kit, layout.get()).exceptionally(this::logError);
            finish(Message.KIT_EDITOR_SAVED);
        }

        private void saveRoom(ItemStack[] storage) {
            List<ItemStack> pool = kits.room(kit.id());
            if (!KitRooms.allows(kit, pool, storage)) {
                messages.send(player, Message.KIT_EDITOR_INVALID);
                fillSaved();
                return;
            }
            List<ItemStack> original = kit.storage();
            boolean unchanged = true;
            for (int slot = 0; slot < KitLayout.STORAGE_SLOTS && unchanged; slot++) {
                ItemStack item = storage[slot] == null || storage[slot].isEmpty() ? null : storage[slot];
                unchanged = sameStack(item, original.get(slot));
            }
            (unchanged ? layouts.reset(player, kit) : layouts.saveRoom(player, kit, storage)).exceptionally(this::logError);
            finish(Message.KIT_EDITOR_SAVED);
        }

        void reset() {
            player.setItemOnCursor(null);
            fillStorage(player.getInventory(), kit.storage());
            messages.send(player, Message.KIT_EDITOR_RESET, formatted("kit", kit.kit().displayName()));
        }

        void finish(Message message) {
            if (finished) {
                return;
            }
            finished = true;
            states.end(player, Activity.KIT_EDITOR);
            messages.send(player, message, formatted("kit", kit.kit().displayName()));
        }

        /** Puts an item held on the cursor into the first free slot (discarded if there is none). */
        private void returnCursor() {
            ItemStack cursor = player.getItemOnCursor();
            if (!cursor.isEmpty()) {
                player.setItemOnCursor(null);
                player.getInventory().addItem(cursor);
            }
        }

        private Void logError(Throwable error) {
            log.error("Could not save the kit layout of " + player.getName() + ": " + error.getMessage());
            return null;
        }
    }

    /** The menu on top of the player's inventory: armor and off-hand for reference, plus the controls. */
    private final class EditorMenu extends Menu {

        private final Session session;
        private final MenuLayout layout;

        EditorMenu(Session session) {
            super(menus.get("editor").rows(0, "none"), messages.render(Message.KIT_EDITOR_TITLE,
                    formatted("kit", session.kit.kit().displayName())));
            this.session = session;
            this.layout = menus.get("editor");
        }

        @Override
        protected void render() {
            clear();
            LoadedKit kit = session.kit;
            ItemStack[] contents = kit.contents();
            Trims.apply(contents, loadouts.trim(session.player.getUniqueId(), kit));
            show("helmet", 11, contents[39]);
            show("chestplate", 20, contents[38]);
            show("leggings", 29, contents[37]);
            show("boots", 38, contents[36]);
            show("off-hand", 21, contents[LoadedKit.OFF_HAND]);
            item(layout, "info", 4, Items.of(Material.BOOK)
                    .text(messages.lines(session.room ? Message.KIT_EDITOR_INFO_ROOM_ICON : Message.KIT_EDITOR_INFO_ICON,
                            formatted("kit", kit.kit().displayName())))
                    .build());
            if (session.room) {
                button(layout, "kit-room", 24, Items.of(Material.CHEST).text(messages.lines(Message.KIT_EDITOR_ROOM_ICON))
                        .build(), click -> {
                            click.feedback(Feedback.NAVIGATE);
                            session.show(new KitRoomMenu(session));
                        });
            }
            if (Trims.hasTrimmableArmor(kit)) {
                button(layout, "trims", 33, Items.of(Material.SMITHING_TABLE)
                        .text(messages.lines(Message.KIT_EDITOR_TRIMS_ICON, trimName(session))).build(),
                        click -> {
                            click.feedback(Feedback.NAVIGATE);
                            session.show(new TrimMenu(session));
                        });
            }
            button(layout, "save", 47, Items.of(Material.LIME_CONCRETE).text(messages.lines(Message.KIT_EDITOR_SAVE_ICON))
                    .build(), click -> {
                        click.quiet();
                        session.save();
                    });
            button(layout, "reset", 49, Items.of(Material.YELLOW_CONCRETE)
                    .text(messages.lines(Message.KIT_EDITOR_RESET_ICON)).build(), click -> {
                        click.quiet();
                        click.pulse();
                        session.reset();
                    });
            button(layout, "cancel", 51, Items.of(Material.RED_CONCRETE)
                    .text(messages.lines(Message.KIT_EDITOR_CANCEL_ICON)).build(),
                    click -> {
                        click.quiet();
                        session.finish(Message.KIT_EDITOR_CANCELLED);
                    });
            fill(layout);
        }

        private void show(String name, int fallback, ItemStack item) {
            if (item != null) {
                item(layout, name, fallback, item);
            }
        }

        @Override
        protected boolean allowsOwnInventory() {
            return true;
        }

        @Override
        protected void onClose(Player closer, InventoryCloseEvent.Reason reason) {
            session.closed(this, reason);
        }
    }

    private TagResolver trimName(Session session) {
        String trim = loadouts.trim(session.player.getUniqueId(), session.kit);
        if (trim == null || Trims.resolve(trim).isEmpty()) {
            return component("trim", messages.render(Message.KIT_TRIM_NONE));
        }
        return component("trim", messages.render(Message.KIT_TRIM_NAME,
                component("pattern", Trims.patternName(Trims.pattern(trim))),
                component("material", Trims.materialName(Trims.material(trim)))));
    }

    /**
     * The kit room: click an item to take a copy (shift-click fills every free slot), put an item from the cursor
     * anywhere in this menu to throw it away.
     */
    private final class KitRoomMenu extends Menu {

        private final Session session;
        private final MenuLayout layout;

        KitRoomMenu(Session session) {
            super(menus.get("kit-room").rows(kits.room(session.kit.id()).size(), "items"),
                    messages.render(Message.KIT_ROOM_TITLE, formatted("kit", session.kit.kit().displayName())));
            this.session = session;
            this.layout = menus.get("kit-room");
        }

        @Override
        protected void render() {
            clear();
            List<ItemStack> pool = kits.room(session.kit.id());
            List<Integer> slots = layout.content("items", pool.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                ItemStack item = pool.get(i);
                button(slots.get(i), item.clone(), click -> {
                    if (trashCursor(click.player())) {
                        click.quiet();
                    } else if (give(click.player(), item, click.isShift())) {
                        click.quiet();
                        click.pulse();
                    } else {
                        click.deny(messages.lines(Message.KIT_ROOM_FULL_ICON));
                    }
                });
            }
            button(layout, "trash", 53, Items.of(Material.LAVA_BUCKET).text(messages.lines(Message.KIT_ROOM_TRASH_ICON))
                    .build(), click -> {
                        if (trashCursor(click.player())) {
                            click.quiet();
                        }
                    });
            item(layout, "info", 45, Items.of(Material.BOOK).text(messages.lines(Message.KIT_ROOM_INFO_ICON)).build());
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        if (trashCursor(click.player())) {
                            click.quiet();
                        } else {
                            click.feedback(Feedback.NAVIGATE);
                            session.show(session.editor);
                        }
                    });
            fill(layout);
        }

        @Override
        protected void onBlankClick(Player player) {
            trashCursor(player);
        }

        private boolean trashCursor(Player player) {
            if (player.getItemOnCursor().isEmpty()) {
                return false;
            }
            player.setItemOnCursor(null);
            messages.send(player, Message.KIT_ROOM_TRASHED);
            return true;
        }

        /** Puts copies into free storage slots (one, or all with shift); {@code false} if there was no room. */
        private boolean give(Player player, ItemStack item, boolean fill) {
            PlayerInventory inventory = player.getInventory();
            int given = 0;
            for (int slot = 0; slot < KitLayout.STORAGE_SLOTS; slot++) {
                ItemStack current = inventory.getItem(slot);
                if (current == null || current.isEmpty()) {
                    inventory.setItem(slot, item.clone());
                    given++;
                    if (!fill) {
                        break;
                    }
                }
            }
            if (given > 0) {
                messages.send(player, Message.KIT_ROOM_TAKEN);
            }
            return given > 0;
        }

        @Override
        protected boolean allowsOwnInventory() {
            return true;
        }

        @Override
        protected void onClose(Player closer, InventoryCloseEvent.Reason reason) {
            session.closed(this, reason);
        }
    }

    /** Armor trims for the kit: pick a pattern and a material; the choice is saved right away. */
    private final class TrimMenu extends Menu {

        private final Session session;
        private final MenuLayout layout;

        TrimMenu(Session session) {
            super(menus.get("trims").rows(Trims.patterns().size() + Trims.materials().size(), "patterns"),
                    messages.render(Message.KIT_TRIM_TITLE, formatted("kit", session.kit.kit().displayName())));
            this.session = session;
            this.layout = menus.get("trims");
        }

        @Override
        protected void render() {
            clear();
            String current = loadouts.trim(session.player.getUniqueId(), session.kit);
            NamespacedKey currentPattern = Trims.pattern(current);
            NamespacedKey currentMaterial = Trims.material(current);
            List<NamespacedKey> patterns = Trims.patterns();
            List<NamespacedKey> materials = Trims.materials();
            List<Integer> patternSlots = layout.content("patterns", patterns.size(), size());
            for (int i = 0; i < patternSlots.size(); i++) {
                NamespacedKey pattern = patterns.get(i);
                boolean selected = pattern.equals(currentPattern);
                button(patternSlots.get(i), Items.of(Trims.patternIcon(pattern))
                        .text(messages.lines(selected ? Message.KIT_TRIM_PATTERN_SELECTED : Message.KIT_TRIM_PATTERN,
                                component("pattern", Trims.patternName(pattern))))
                        .glow(selected).build(),
                        click -> {
                            click.feedback(Feedback.TOGGLE_ON);
                            choose(pattern, currentMaterial != null ? currentMaterial : defaultMaterial(materials));
                        });
            }
            List<Integer> materialSlots = layout.content("materials", materials.size(), size());
            for (int i = 0; i < materialSlots.size(); i++) {
                NamespacedKey material = materials.get(i);
                boolean selected = material.equals(currentMaterial);
                button(materialSlots.get(i), Items.of(Trims.materialIcon(material))
                        .text(messages.lines(selected ? Message.KIT_TRIM_MATERIAL_SELECTED : Message.KIT_TRIM_MATERIAL,
                                component("material", Trims.materialName(material))))
                        .glow(selected).build(),
                        click -> {
                            click.feedback(Feedback.TOGGLE_ON);
                            choose(currentPattern != null ? currentPattern : patterns.getFirst(), material);
                        });
            }
            ItemStack[] contents = session.kit.contents();
            Trims.apply(contents, current);
            for (int slot : new int[] {38, 39, 37, 36}) {
                if (contents[slot] != null) {
                    item(layout, "preview", 45, contents[slot]);
                    break;
                }
            }
            button(layout, "clear", 53, Items.of(Material.BARRIER).text(messages.lines(Message.KIT_TRIM_CLEAR_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.TOGGLE_OFF);
                        save(null);
                    });
            button(layout, "back", 49, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                    click -> {
                        click.feedback(Feedback.NAVIGATE);
                        session.show(session.editor);
                    });
            fill(layout);
        }

        private NamespacedKey defaultMaterial(List<NamespacedKey> materials) {
            NamespacedKey iron = NamespacedKey.minecraft("iron");
            return materials.contains(iron) ? iron : materials.getFirst();
        }

        private void choose(NamespacedKey pattern, NamespacedKey material) {
            save(Trims.encode(pattern, material));
        }

        private void save(String trim) {
            Player player = session.player;
            settings.set(player, settings.get(player.getUniqueId()).withTrim(session.kit.id(), trim));
            render();
        }

        @Override
        protected void onClose(Player closer, InventoryCloseEvent.Reason reason) {
            session.closed(this, reason);
        }
    }

    /** Two stacks are interchangeable if they are the same item with the same amount. */
    static boolean sameStack(ItemStack a, ItemStack b) {
        return Objects.equals(a, b) || (a != null && b != null && a.getAmount() == b.getAmount() && a.isSimilar(b));
    }
}
