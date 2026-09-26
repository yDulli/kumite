package gg.kumite.paper.duel;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/**
 * {@code /duel <player>} without a kit: pick the kit of the challenge.
 */
final class DuelKitMenu extends Menu {

    private final List<LoadedKit> kits;
    private final MessageService messages;
    private final MenuLayout layout;
    private final Player target;
    private final Consumer<LoadedKit> choose;

    DuelKitMenu(List<LoadedKit> kits, MessageService messages, MenuLayout layout, Player target,
                Consumer<LoadedKit> choose) {
        super(layout.rows(kits.size(), "kits"), messages.render(Message.DUEL_MENU_TITLE,
                placeholder("player", target.getName())));
        this.kits = kits;
        this.messages = messages;
        this.layout = layout;
        this.target = target;
        this.choose = choose;
    }

    @Override
    protected void render() {
        clear();
        item(layout, "info", -1, Items.head(target.getUniqueId(), target.getName())
                .text(messages.lines(Message.DUEL_MENU_INFO, placeholder("player", target.getName()))).build());
        List<Integer> slots = layout.content("kits", kits.size(), size());
        for (int i = 0; i < slots.size(); i++) {
            LoadedKit kit = kits.get(i);
            button(slots.get(i), Items.from(kit.icon())
                    .text(messages.lines(Message.DUEL_MENU_KIT, formatted("kit", kit.kit().displayName())))
                    .build(), click -> {
                        click.player().closeInventory();
                        // The challenge message brings its own sound.
                        click.quiet();
                        choose.accept(kit);
                    });
        }
        fill(layout);
    }
}
