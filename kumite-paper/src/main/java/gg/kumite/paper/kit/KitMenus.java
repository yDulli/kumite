package gg.kumite.paper.kit;

import static gg.kumite.paper.message.MessageService.formatted;

import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Player-facing kit menus: kit selection for the editor and the read-only preview.
 */
final class KitMenus {

    private KitMenus() {
    }

    /** Lists all kits. Click edits the layout, right-click previews. */
    static final class Select extends Menu {

        private final List<LoadedKit> kits;
        private final MessageService messages;
        private final MenuLayout layout;
        private final KitLayoutService layouts;
        private final Player viewer;
        private final Consumer<LoadedKit> edit;
        private final Consumer<LoadedKit> preview;

        Select(List<LoadedKit> kits, MessageService messages, MenuLayout layout, KitLayoutService layouts, Player viewer,
               Consumer<LoadedKit> edit, Consumer<LoadedKit> preview) {
            super(layout.rows(kits.size(), "kits"), messages.render(Message.KIT_SELECT_TITLE));
            this.kits = kits;
            this.messages = messages;
            this.layout = layout;
            this.layouts = layouts;
            this.viewer = viewer;
            this.edit = edit;
            this.preview = preview;
        }

        @Override
        protected void render() {
            clear();
            item(layout, "info", -1, Items.of(Material.WRITABLE_BOOK).text(messages.lines(Message.KIT_SELECT_INFO)).build());
            List<Integer> slots = layout.content("kits", kits.size(), size());
            for (int i = 0; i < slots.size(); i++) {
                LoadedKit kit = kits.get(i);
                boolean custom = layouts.hasCustomLayout(viewer.getUniqueId(), kit);
                List<Component> lore = messages.lines(custom ? Message.KIT_SELECT_LORE_CUSTOM : Message.KIT_SELECT_LORE_DEFAULT);
                ItemStack icon = Items.from(kit.icon())
                        .name(messages.format(kit.kit().displayName()))
                        .loreLines(lore)
                        .glow(custom)
                        .build();
                button(slots.get(i), icon, click -> {
                    click.feedback(Feedback.NAVIGATE);
                    if (click.isRight()) {
                        preview.accept(kit);
                    } else {
                        edit.accept(kit);
                    }
                });
            }
            fill(layout);
        }
    }

    /** Shows a kit's items the way they sit in the inventory. */
    static final class Preview extends Menu {

        private final LoadedKit kit;
        private final ItemStack[] items;
        private final MessageService messages;
        private final Runnable back;

        /**
         * @param items the kit's 41 slots as the viewer would get them (with their layout applied)
         * @param back  action of the back button, or {@code null} for none
         */
        Preview(LoadedKit kit, ItemStack[] items, MessageService messages, Runnable back) {
            super(6, messages.render(Message.KIT_PREVIEW_TITLE, formatted("kit", kit.kit().displayName())));
            this.kit = kit;
            this.items = items;
            this.messages = messages;
            this.back = back;
        }

        @Override
        protected void render() {
            clear();
            // Rows 0-2: main inventory (slots 9-35), row 3: hotbar (slots 0-8), like the real inventory.
            for (int slot = 9; slot < 36; slot++) {
                show(slot - 9, items[slot]);
            }
            for (int slot = 0; slot < 9; slot++) {
                show(27 + slot, items[slot]);
            }
            // Row 5: helmet, chestplate, leggings, boots, off-hand.
            show(45, items[39]);
            show(46, items[38]);
            show(47, items[37]);
            show(48, items[36]);
            show(50, items[LoadedKit.OFF_HAND]);
            if (back != null) {
                button(53, Items.of(Material.ARROW).text(messages.lines(Message.KIT_PREVIEW_BACK_ICON)).build(),
                        click -> {
                            click.feedback(Feedback.NAVIGATE);
                            back.run();
                        });
            }
            item(49, Items.from(kit.icon()).name(messages.format(kit.kit().displayName())).build());
        }

        private void show(int slot, ItemStack item) {
            if (item != null) {
                item(slot, item.clone());
            }
        }
    }
}
