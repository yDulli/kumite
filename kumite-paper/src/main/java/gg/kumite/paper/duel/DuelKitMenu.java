package gg.kumite.paper.duel;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import java.util.function.Consumer;

/**
 * {@code /duel <player>} without a kit: pick the kit of the challenge.
 */
final class DuelKitMenu extends Menu {

    private final List<LoadedKit> kits;
    private final MessageService messages;
    private final Consumer<LoadedKit> choose;

    DuelKitMenu(List<LoadedKit> kits, MessageService messages, String target, Consumer<LoadedKit> choose) {
        super(Math.clamp((kits.size() + 8) / 9, 1, 6), messages.render(Message.DUEL_MENU_TITLE, placeholder("player", target)));
        this.kits = kits;
        this.messages = messages;
        this.choose = choose;
    }

    @Override
    protected void render() {
        clear();
        for (int slot = 0; slot < kits.size() && slot < 54; slot++) {
            LoadedKit kit = kits.get(slot);
            button(slot, Items.from(kit.icon())
                    .text(messages.lines(Message.DUEL_MENU_KIT, formatted("kit", kit.kit().displayName())))
                    .build(), click -> {
                        click.player().closeInventory();
                        choose.accept(kit);
                    });
        }
    }
}
