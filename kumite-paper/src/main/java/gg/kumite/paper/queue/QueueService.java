package gg.kumite.paper.queue;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.queue.UnrankedQueue;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.config.MatchSettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The unranked 1v1 queue per kit. Two players in the same kit's queue are paired immediately.
 */
public final class QueueService {

    private final UnrankedQueue queue = new UnrankedQueue();
    private final KitService kits;
    private final MatchService matches;
    private final PlayerStateService states;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<MatchSettings> settings;
    private final KumiteLogger log;
    private final Set<QueueMenu> openMenus = new HashSet<>();
    private TaskHandle ticker;

    public QueueService(KitService kits, MatchService matches, PlayerStateService states, MessageService messages,
                        PaperScheduler scheduler, Supplier<MatchSettings> settings, KumiteLogger log) {
        this.kits = kits;
        this.matches = matches;
        this.states = states;
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
    }

    /** Registers the quit handler and starts the once-per-second update (action bar, open menus). */
    public void start() {
        states.onInterrupt(Activity.QUEUE, (player, activity) -> queue.leave(player.getUniqueId()));
        ticker = scheduler.runSyncTimer(this::tick, 20, 20);
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
    }

    /** Opens the kit selection. */
    public void openMenu(Player player) {
        List<LoadedKit> all = List.copyOf(kits.kits());
        if (all.isEmpty()) {
            messages.send(player, Message.QUEUE_NO_KITS);
            return;
        }
        new QueueMenu(this, all, messages, player).open(player);
    }

    void menuOpened(QueueMenu menu) {
        openMenus.add(menu);
    }

    void menuClosed(QueueMenu menu) {
        openMenus.remove(menu);
    }

    /**
     * Joins the kit's queue. Clicking the kit one is already queued for leaves the queue instead; another kit
     * switches queues.
     */
    public void join(Player player, LoadedKit kit) {
        UUID id = player.getUniqueId();
        Optional<UnrankedQueue.Entry> current = queue.entry(id);
        if (current.isPresent()) {
            if (current.get().kit().equals(kit.id())) {
                leave(player);
                return;
            }
            queue.leave(id);
        } else if (states.isBusy(player)) {
            messages.send(player, Message.GENERAL_BUSY);
            return;
        }
        int limit = settings.get().pingLimit();
        if (limit > 0 && player.getPing() > limit && !player.hasPermission(Permissions.BYPASS_PING_LIMIT)) {
            messages.send(player, Message.QUEUE_PING_TOO_HIGH, placeholder("ping", player.getPing()),
                    placeholder("limit", limit));
            states.exit(id, Activity.QUEUE);
            return;
        }
        if (!matches.hasArenaFor(kit)) {
            messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            states.exit(id, Activity.QUEUE);
            return;
        }
        if (!states.is(player, Activity.QUEUE)) {
            states.enter(player, Activity.QUEUE);
        }
        Optional<UnrankedQueue.Pair> pair = queue.join(id, kit.id(), System.currentTimeMillis());
        messages.send(player, Message.QUEUE_JOINED, formatted("kit", kit.kit().displayName()));
        log.debug(DebugCategory.GENERAL, () -> player.getName() + " joined the " + kit.id() + " queue");
        pair.ifPresent(this::pairUp);
        refreshMenus();
    }

    private void pairUp(UnrankedQueue.Pair pair) {
        Player first = Bukkit.getPlayer(pair.first().player());
        Player second = Bukkit.getPlayer(pair.second().player());
        LoadedKit kit = kits.kit(pair.first().kit()).orElse(null);
        if (first == null || second == null || kit == null) {
            // Should not happen (quits leave the queue); put whoever is still here back in front.
            for (UnrankedQueue.Entry entry : List.of(pair.first(), pair.second())) {
                if (Bukkit.getPlayer(entry.player()) != null && kit != null) {
                    queue.requeue(entry);
                } else {
                    states.exit(entry.player(), Activity.QUEUE);
                }
            }
            return;
        }
        MatchService.StartResult result = matches.start(first, second, kit, Match.Origin.QUEUE);
        if (result != MatchService.StartResult.STARTED) {
            for (Player player : List.of(first, second)) {
                states.exit(player.getUniqueId(), Activity.QUEUE);
                messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            }
        }
    }

    /**
     * Leaves the queue.
     *
     * @return {@code false} if the player was not queued
     */
    public boolean leave(Player player) {
        Optional<UnrankedQueue.Entry> entry = queue.entry(player.getUniqueId());
        if (entry.isEmpty()) {
            return false;
        }
        queue.leave(player.getUniqueId());
        states.exit(player.getUniqueId(), Activity.QUEUE);
        String kitName = kits.kit(entry.get().kit()).map(kit -> kit.kit().displayName()).orElse(entry.get().kit());
        messages.send(player, Message.QUEUE_LEFT, formatted("kit", kitName));
        refreshMenus();
        return true;
    }

    /** The kit a player is queued for. */
    public Optional<String> queuedKit(UUID player) {
        return queue.entry(player).map(UnrankedQueue.Entry::kit);
    }

    public int queued(String kitId) {
        return queue.size(kitId);
    }

    public int fighting(String kitId) {
        return matches.playersInMatches(kitId);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            queue.entry(player.getUniqueId()).ifPresent(entry -> {
                long seconds = (now - entry.joinedAt()) / 1000;
                String kitName = kits.kit(entry.kit()).map(kit -> kit.kit().displayName()).orElse(entry.kit());
                messages.send(player, Message.QUEUE_SEARCHING, formatted("kit", kitName),
                        placeholder("time", String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)));
            });
        }
        refreshMenus();
    }

    private void refreshMenus() {
        for (QueueMenu menu : List.copyOf(openMenus)) {
            menu.refresh();
        }
    }
}
