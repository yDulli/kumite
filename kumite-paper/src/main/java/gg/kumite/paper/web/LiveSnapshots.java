package gg.kumite.paper.web;

import gg.kumite.core.match.MatchState;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.queue.QueueService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Bukkit;

/**
 * What is happening right now – running matches, waiting players, players online – copied on the main thread once a
 * second, so the web threads never touch live game state.
 */
public final class LiveSnapshots {

    private final MatchService matches;
    private final QueueService queues;
    private final KitService kits;
    private volatile WebModel.Live current = new WebModel.Live(0, 0, List.of(), List.of(), 0);

    public LiveSnapshots(MatchService matches, QueueService queues, KitService kits) {
        this.matches = matches;
        this.queues = queues;
        this.kits = kits;
    }

    /** The latest snapshot; any thread. */
    public WebModel.Live get() {
        return current;
    }

    /** Takes a new snapshot. Main thread. */
    public void update() {
        List<WebModel.LiveMatch> running = new ArrayList<>();
        for (Match match : matches.matches()) {
            if (match.state() == MatchState.ENDING || match.state() == MatchState.CLEANUP) {
                continue;
            }
            Map<Integer, List<WebModel.LivePlayer>> teams = new TreeMap<>();
            for (Match.Participant participant : match.participants()) {
                teams.computeIfAbsent(participant.team(), team -> new ArrayList<>())
                        .add(new WebModel.LivePlayer(participant.uuid().toString(), participant.name(),
                                match.isBot(participant.uuid())));
            }
            long started = match.fightStartedAt() > 0 ? match.fightStartedAt() : match.createdAt();
            running.add(new WebModel.LiveMatch(match.kit().id(), match.mode().id(), match.isRanked(), started,
                    match.score(), match.spectators().size(), teams.values().stream().map(List::copyOf).toList()));
        }
        running.sort(Comparator.comparingLong(WebModel.LiveMatch::startedAt));
        List<WebModel.LiveQueue> waiting = new ArrayList<>();
        for (LoadedKit kit : kits.kits()) {
            waiting.add(new WebModel.LiveQueue(kit.id(), queues.queued(kit.id(), QueueService.Type.UNRANKED),
                    queues.queued(kit.id(), QueueService.Type.RANKED), queues.queued(kit.id(), QueueService.Type.DUO)));
        }
        current = new WebModel.Live(Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(), List.copyOf(running),
                List.copyOf(waiting), System.currentTimeMillis());
    }
}
