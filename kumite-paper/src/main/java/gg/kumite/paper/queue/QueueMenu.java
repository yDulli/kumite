package gg.kumite.paper.queue;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.menu.PlayTabs;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.queue.QueueService.Type;
import gg.kumite.paper.ranked.RankedDisplay;
import gg.kumite.paper.ranked.RatingService;
import java.util.List;
import java.util.OptionalInt;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;

/**
 * {@code /queue}, {@code /ranked} and {@code /2v2}: every kit with live numbers of players waiting and fighting, in
 * the ranked menu also the viewer's own standing. Click joins, click again leaves.
 */
final class QueueMenu extends Menu {

    private final QueueService queues;
    private final List<LoadedKit> kits;
    private final MessageService messages;
    private final MenuLayout layout;
    private final RankedDisplay display;
    private final RatingService ratings;
    private final Player viewer;
    private final Type type;
    private final String season;

    QueueMenu(QueueService queues, List<LoadedKit> kits, MessageService messages, MenuLayout layout,
              RankedDisplay display, RatingService ratings, Player viewer, Type type, String season) {
        super(layout.rows(kits.size(), "kits"), messages.render(switch (type) {
            case UNRANKED -> Message.QUEUE_MENU_TITLE;
            case RANKED -> Message.QUEUE_RANKED_MENU_TITLE;
            case DUO -> Message.QUEUE_DUO_MENU_TITLE;
        }));
        this.queues = queues;
        this.kits = kits;
        this.messages = messages;
        this.layout = layout;
        this.display = display;
        this.ratings = ratings;
        this.viewer = viewer;
        this.type = type;
        this.season = season;
    }

    @Override
    protected void render() {
        queues.menuOpened(this);
        clear();
        QueueService.Queued queued = queues.queued(viewer.getUniqueId()).orElse(null);
        int totalQueued = 0;
        int totalFighting = 0;
        for (LoadedKit kit : kits) {
            totalQueued += queues.queued(kit.id(), type);
            totalFighting += queues.fighting(kit.id(), type);
        }
        item(layout, "info", -1, Items.head(viewer.getUniqueId(), viewer.getName()).text(messages.lines(switch (type) {
            case UNRANKED -> Message.QUEUE_MENU_INFO;
            case RANKED -> Message.QUEUE_RANKED_MENU_INFO;
            case DUO -> Message.QUEUE_DUO_MENU_INFO;
        }, placeholder("player", viewer.getName()), placeholder("season", season),
                placeholder("queued", totalQueued), placeholder("fighting", totalFighting))).build());
        List<Integer> slots = layout.content("kits", kits.size(), size());
        for (int i = 0; i < slots.size(); i++) {
            LoadedKit kit = kits.get(i);
            boolean inThisQueue = queued != null && queued.kit().equals(kit.id()) && queued.type() == type;
            int waiting = queues.queued(kit.id(), type);
            int fighting = queues.fighting(kit.id(), type);
            Message text = switch (type) {
                case UNRANKED -> inThisQueue ? Message.QUEUE_MENU_KIT_QUEUED : Message.QUEUE_MENU_KIT;
                case RANKED -> inThisQueue ? Message.QUEUE_RANKED_MENU_KIT_QUEUED : Message.QUEUE_RANKED_MENU_KIT;
                case DUO -> inThisQueue ? Message.QUEUE_DUO_MENU_KIT_QUEUED : Message.QUEUE_DUO_MENU_KIT;
            };
            button(slots.get(i), Items.from(kit.icon())
                    .text(messages.lines(text,
                            formatted("kit", kit.kit().displayName()),
                            placeholder("queued", waiting),
                            placeholder("fighting", fighting),
                            component("standing", type == Type.RANKED
                                    ? display.standing(ratings.rating(viewer.getUniqueId(), kit.id()), OptionalInt.empty())
                                    : Component.empty())))
                    .amount(Math.max(1, waiting + fighting))
                    .glow(inThisQueue)
                    .build(), click -> {
                        Player player = click.player();
                        player.closeInventory();
                        queues.join(player, kit, type);
                        boolean queuedNow = queues.queued(player.getUniqueId())
                                .filter(entry -> entry.kit().equals(kit.id()) && entry.type() == type).isPresent();
                        if (queuedNow) {
                            click.feedback(Feedback.SUCCESS);
                        } else if (inThisQueue) {
                            click.feedback(Feedback.TOGGLE_OFF);
                        } else {
                            // Refused or still loading: the message that says why brings its own sound.
                            click.quiet();
                        }
                    });
        }
        PlayTabs.render(layout, messages, switch (type) {
            case UNRANKED -> PlayTabs.Tab.UNRANKED;
            case RANKED -> PlayTabs.Tab.RANKED;
            case DUO -> PlayTabs.Tab.DUO;
        }, size(), this::button);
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
