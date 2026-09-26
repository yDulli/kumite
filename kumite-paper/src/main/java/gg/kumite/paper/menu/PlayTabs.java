package gg.kumite.paper.menu;

import static gg.kumite.paper.message.MessageService.component;

import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * The row of tabs at the bottom of the play menus: unranked, ranked, 2v2 and bot fights. A tab runs the command of
 * its menu, so the menus stay independent of each other.
 */
public final class PlayTabs {

    /** One play menu. */
    public enum Tab {
        UNRANKED("tab-unranked", "queue", Material.IRON_SWORD, Message.TAB_UNRANKED),
        RANKED("tab-ranked", "ranked", Material.DIAMOND_SWORD, Message.TAB_RANKED),
        DUO("tab-2v2", "2v2", Material.GOLDEN_SWORD, Message.TAB_DUO),
        BOT("tab-bot", "bot", Material.ZOMBIE_HEAD, Message.TAB_BOT);

        private final String slot;
        private final String command;
        private final Material icon;
        private final Message text;

        Tab(String slot, String command, Material icon, Message text) {
            this.slot = slot;
            this.command = command;
            this.icon = icon;
            this.text = text;
        }
    }

    /** Adds a button to the menu that is being rendered ({@code this::button} in a {@link Menu}). */
    @FunctionalInterface
    public interface Buttons {
        void add(int slot, ItemStack icon, Consumer<Menu.Click> action);
    }

    private PlayTabs() {
    }

    /** The tabs at their slots of the layout (inside a menu of {@code menuSize} slots); the open one glows. */
    public static void render(MenuLayout layout, MessageService messages, Tab open, int menuSize, Buttons buttons) {
        for (Tab tab : Tab.values()) {
            int slot = layout.slot(tab.slot, -1);
            if (slot < 0 || slot >= menuSize) {
                continue;
            }
            boolean current = tab == open;
            ItemStack icon = Items.of(tab.icon).text(messages.lines(tab.text,
                    component("state", messages.render(current ? Message.TAB_OPEN : Message.TAB_SWITCH))))
                    .glow(current).build();
            buttons.add(slot, icon, click -> {
                if (current) {
                    return;
                }
                click.feedback(Feedback.NAVIGATE);
                click.player().performCommand(tab.command);
            });
        }
    }
}
