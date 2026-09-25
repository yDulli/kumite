package gg.kumite.paper.queue;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.ranked.RankedDisplay;
import gg.kumite.paper.ranked.RatingService;
import java.util.List;
import java.util.OptionalInt;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;

/**
 * {@code /queue} and {@code /ranked}: every kit with live numbers of players waiting and fighting, in the ranked
 * menu also the viewer's own standing. Click joins, click again leaves.
 */
final class QueueMenu extends Menu {

    private final QueueService queues;
    private final List<LoadedKit> kits;
    private final MessageService messages;
    private final MenuLayout layout;
    private final RankedDisplay display;
    private final RatingService ratings;
    private final Player viewer;
    private final boolean ranked;

    QueueMenu(QueueService queues, List<LoadedKit> kits, MessageService messages, MenuLayout layout,
              RankedDisplay display, RatingService ratings, Player viewer, boolean ranked) {
        super(layout.rows(kits.size(), "kits"),
                messages.render(ranked ? Message.QUEUE_RANKED_MENU_TITLE : Message.QUEUE_MENU_TITLE));
        this.queues = queues;
        this.kits = kits;
        this.messages = messages;
        this.layout = layout;
        this.display = display;
        this.ratings = ratings;
        this.viewer = viewer;
        this.ranked = ranked;
    }

    @Override
    protected void render() {
        queues.menuOpened(this);
        clear();
        QueueService.Queued queued = queues.queued(viewer.getUniqueId()).orElse(null);
        List<Integer> slots = layout.content("kits", kits.size(), size());
        for (int i = 0; i < slots.size(); i++) {
            LoadedKit kit = kits.get(i);
            boolean inThisQueue = queued != null && queued.kit().equals(kit.id()) && queued.ranked() == ranked;
            int waiting = queues.queued(kit.id(), ranked);
            int fighting = queues.fighting(kit.id(), ranked);
            Message text;
            if (ranked) {
                text = inThisQueue ? Message.QUEUE_RANKED_MENU_KIT_QUEUED : Message.QUEUE_RANKED_MENU_KIT;
            } else {
                text = inThisQueue ? Message.QUEUE_MENU_KIT_QUEUED : Message.QUEUE_MENU_KIT;
            }
            button(slots.get(i), Items.from(kit.icon())
                    .text(messages.lines(text,
                            formatted("kit", kit.kit().displayName()),
                            placeholder("queued", waiting),
                            placeholder("fighting", fighting),
                            component("standing", ranked
                                    ? display.standing(ratings.rating(viewer.getUniqueId(), kit.id()), OptionalInt.empty())
                                    : Component.empty())))
                    .amount(Math.max(1, waiting + fighting))
                    .glow(inThisQueue)
                    .build(), click -> {
                        click.player().closeInventory();
                        queues.join(click.player(), kit, ranked);
                    });
        }
        fill(layout);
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
