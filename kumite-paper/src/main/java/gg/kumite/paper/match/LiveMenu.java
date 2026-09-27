package gg.kumite.paper.match;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.match.MatchState;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.menu.Items;
import gg.kumite.paper.menu.Menu;
import gg.kumite.paper.menu.MenuLayout;
import gg.kumite.paper.menu.MenuSounds.Feedback;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.PaperScheduler;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;

/**
 * {@code /spectate} without a name: every running match, updated every second; a click starts watching it.
 */
final class LiveMenu extends Menu {

    private final MatchService matches;
    private final MessageService messages;
    private final MenuLayout layout;
    private final Player viewer;
    private TaskHandle refresh;

    private LiveMenu(MatchService matches, MessageService messages, MenuLayout layout, Player viewer) {
        super(layout.rows(0, "matches"), messages.render(Message.LIVE_MENU_TITLE));
        this.matches = matches;
        this.messages = messages;
        this.layout = layout;
        this.viewer = viewer;
    }

    /** Opens the menu and keeps it up to date while it is open. */
    static void open(MatchService matches, MessageService messages, MenuLayout layout, PaperScheduler scheduler,
                     Player viewer) {
        LiveMenu menu = new LiveMenu(matches, messages, layout, viewer);
        menu.open(viewer);
        menu.refresh = scheduler.runSyncTimer(menu::update, 20, 20);
    }

    private void update() {
        if (viewer.isOnline() && viewer.getOpenInventory().getTopInventory().getHolder(false) == this) {
            render();
        } else if (refresh != null) {
            refresh.cancel();
        }
    }

    @Override
    protected void render() {
        clear();
        List<Match> live = matches.matches().stream()
                .filter(match -> match.state() != MatchState.CLEANUP && match.state() != MatchState.ENDING)
                .sorted(Comparator.comparingLong(Match::createdAt))
                .toList();
        item(layout, "info", 4, Items.of(Material.ENDER_EYE)
                .text(messages.lines(Message.LIVE_MENU_INFO, placeholder("matches", live.size()))).build());
        if (live.isEmpty()) {
            item(layout, "empty", 22, Items.of(Material.PAPER).text(messages.lines(Message.LIVE_MENU_EMPTY)).build());
        }
        List<Integer> slots = layout.content("matches", live.size(), size());
        long now = System.currentTimeMillis();
        for (int i = 0; i < slots.size(); i++) {
            Match match = live.get(i);
            Player target = watchable(match);
            long since = match.fightStartedAt() > 0 ? match.fightStartedAt() : match.createdAt();
            button(slots.get(i), Items.from(match.kit().icon()).text(messages.lines(Message.LIVE_MENU_MATCH,
                    formatted("kit", match.kit().kit().displayName()),
                    component("mode", messages.render(MatchService.modeLabel(match.mode()))),
                    placeholder("players", teams(match)),
                    placeholder("time", MatchSummary.duration(now - since)),
                    placeholder("score", match.score()),
                    placeholder("spectators", match.spectators().size()))).glow(match.isRanked()).build(), click -> {
                        if (target == null) {
                            click.feedback(Feedback.ERROR);
                            return;
                        }
                        click.quiet();
                        click.player().closeInventory();
                        click.player().performCommand("spectate " + target.getName());
                    });
        }
        fill(layout);
    }

    /** A player of the match who is online, to watch the match through. */
    private static Player watchable(Match match) {
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player != null && !participant.hasLeft()) {
                return player;
            }
        }
        return null;
    }

    /** "A, B vs C, D". */
    private static String teams(Match match) {
        Map<Integer, List<String>> byTeam = new TreeMap<>();
        for (Match.Participant participant : match.participants()) {
            byTeam.computeIfAbsent(participant.team(), team -> new ArrayList<>()).add(participant.name());
        }
        return byTeam.values().stream().map(names -> String.join(", ", names)).collect(Collectors.joining(" vs "));
    }

    @Override
    protected void onClose(Player player, InventoryCloseEvent.Reason reason) {
        if (refresh != null) {
            refresh.cancel();
        }
    }
}
