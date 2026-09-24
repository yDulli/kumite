package gg.kumite.paper.queue;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;

/**
 * {@code /queue}: every kit with live numbers of players waiting and fighting. Click joins, click again leaves.
 */
final class QueueMenu extends Menu {

    private final QueueService queues;
    private final List<LoadedKit> kits;
    private final MessageService messages;
    private final Player viewer;

    QueueMenu(QueueService queues, List<LoadedKit> kits, MessageService messages, Player viewer) {
        super(Math.clamp((kits.size() + 8) / 9, 1, 6), messages.render(Message.QUEUE_MENU_TITLE));
        this.queues = queues;
        this.kits = kits;
        this.messages = messages;
        this.viewer = viewer;
    }

    @Override
    protected void render() {
        queues.menuOpened(this);
        clear();
        String queuedKit = queues.queuedKit(viewer.getUniqueId()).orElse(null);
        for (int slot = 0; slot < kits.size() && slot < 54; slot++) {
            LoadedKit kit = kits.get(slot);
            boolean queued = kit.id().equals(queuedKit);
            int waiting = queues.queued(kit.id());
            int fighting = queues.fighting(kit.id());
            button(slot, Items.from(kit.icon())
                    .text(messages.lines(queued ? Message.QUEUE_MENU_KIT_QUEUED : Message.QUEUE_MENU_KIT,
                            formatted("kit", kit.kit().displayName()),
                            placeholder("queued", waiting),
                            placeholder("fighting", fighting)))
                    .amount(Math.max(1, waiting + fighting))
                    .glow(queued)
                    .build(), click -> {
                        click.player().closeInventory();
                        queues.join(click.player(), kit);
                    });
        }
    }

    void refresh() {
        if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
            render();
        } else {
            queues.menuClosed(this);
        }
    }

    @Override
    protected void onClose(Player player, InventoryCloseEvent.Reason reason) {
        queues.menuClosed(this);
    }
}
