package gg.kumite.paper.event;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.kumite.core.event.Bracket;
import gg.kumite.core.event.KingOfTheHill;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.MatchMode;
import gg.kumite.core.match.MatchState;
import gg.kumite.core.match.SpawnLayout;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.core.util.Ulid;
import gg.kumite.paper.config.EventSettings;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.FinishedMatch;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.ranked.RatingService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.EventRepository;
import gg.kumite.paper.web.WebModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Events: one at a time, hosted with {@code /event host}, announced to everyone with a join button.
 *
 * <ul>
 *   <li><b>Tournament</b>: a single-elimination bracket (seeded by rating in ranked kits, otherwise at random); every
 *   pairing is a normal unranked 1v1 that starts as soon as both players are free.</li>
 *   <li><b>Sumo event</b>: two random players fight while everyone else watches; the loser is out.</li>
 *   <li><b>King of the hill</b>: one free-for-all; standing alone on the middle of the arena scores a point per
 *   second, the target or being the last one standing wins.</li>
 * </ul>
 *
 * Players waiting for their next fight are in the {@link Activity#EVENT} state (no queues, duels or bots). Main
 * thread; {@link #live()} is safe from the web threads.
 */
public final class EventService implements Listener {

    /** The kinds of events. */
    public enum Type {
        TOURNAMENT, SUMO, KOTH;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Type> byId(String id) {
            for (Type type : values()) {
                if (type.id().equalsIgnoreCase(id)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    private enum Phase {
        SIGNUP, RUNNING
    }

    /** One fight of a Sumo event. */
    private static final class Fight {
        private final Bracket.Entrant first;
        private final Bracket.Entrant second;
        private Bracket.Entrant winner;
        private String matchId;
        private boolean watched;

        Fight(Bracket.Entrant first, Bracket.Entrant second) {
            this.first = first;
            this.second = second;
        }
    }

    private final class Event {
        private final String id;
        private final Type type;
        private final LoadedKit kit;
        private final String host;
        private final int target;
        private final Map<UUID, String> players = new LinkedHashMap<>();
        private final Set<UUID> active = new LinkedHashSet<>();
        private Phase phase = Phase.SIGNUP;
        private long signupEnds;
        private long startedAt;
        private int reminded = Integer.MAX_VALUE;
        // Tournament
        private Bracket bracket;
        private final Map<String, Bracket.Match> byMatch = new HashMap<>();
        private final Map<Bracket.Match, Integer> replays = new HashMap<>();
        private int announcedRound = -1;
        // Sumo
        private final List<Fight> fights = new ArrayList<>();
        private Fight current;
        private long nextFightAt;
        // King of the hill
        private KingOfTheHill hill;
        private String kothMatch;
        private boolean hillAnnounced;

        Event(String id, Type type, LoadedKit kit, String host, int target) {
            this.id = id;
            this.type = type;
            this.kit = kit;
            this.host = host;
            this.target = target;
        }

        Bracket.Entrant entrant(UUID player) {
            return new Bracket.Entrant(player, players.getOrDefault(player, "?"));
        }
    }

    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    private final MatchService matches;
    private final PlayerStateService states;
    private final PartyService parties;
    private final RatingService ratings;
    private final EventRepository repository;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<EventSettings> settings;
    private final KumiteLogger log;
    private Event current;
    private volatile WebModel.EventDetail live;
    private TaskHandle ticker;

    public EventService(MatchService matches, PlayerStateService states, PartyService parties, RatingService ratings,
                        EventRepository repository, MessageService messages, PaperScheduler scheduler,
                        Supplier<EventSettings> settings, KumiteLogger log) {
        this.matches = matches;
        this.states = states;
        this.parties = parties;
        this.ratings = ratings;
        this.repository = repository;
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
    }

    public void start() {
        ticker = scheduler.runSyncTimer(this::tick, 20, 20);
        matches.onEnd(this::matchEnded);
        matches.onCleanup(this::matchCleaned);
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
        if (current != null) {
            for (UUID player : current.players.keySet()) {
                states.exit(player, Activity.EVENT);
            }
            current = null;
        }
    }

    /** The running event for the web pages, or {@code null}. Safe from any thread. */
    public WebModel.EventDetail live() {
        return live;
    }

    public EventSettings settings() {
        return settings.get();
    }

    // ─── Hosting and signing up ───────────────────────────────────────────────

    public void host(Player host, Type type, LoadedKit kit, Integer points) {
        if (current != null) {
            messages.send(host, Message.EVENT_RUNNING, component("type", typeName(current.type)));
            return;
        }
        long now = System.currentTimeMillis();
        int target = points != null ? points : settings.get().kothPoints();
        current = new Event(Ulid.next(now, ThreadLocalRandom.current()), type, kit, host.getName(), target);
        current.signupEnds = now + settings.get().signupTime().toMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            messages.send(player, Message.EVENT_ANNOUNCE, component("type", typeName(type)),
                    formatted("kit", kit.kit().displayName()), placeholder("host", host.getName()),
                    placeholder("seconds", settings.get().signupTime().toSeconds()), runCommand("join", "/event join"));
        }
        log.info(host.getName() + " hosts a " + type.id() + " in " + kit.id());
        publish();
    }

    public void join(Player player) {
        Event event = current;
        if (event == null) {
            messages.send(player, Message.EVENT_NONE);
            return;
        }
        if (event.phase != Phase.SIGNUP) {
            messages.send(player, Message.EVENT_CLOSED);
            return;
        }
        if (event.players.containsKey(player.getUniqueId())) {
            messages.send(player, Message.EVENT_ALREADY);
            return;
        }
        if (event.players.size() >= settings.get().maxPlayers()) {
            messages.send(player, Message.EVENT_FULL, placeholder("max", settings.get().maxPlayers()));
            return;
        }
        if (parties.isInParty(player.getUniqueId())) {
            messages.send(player, Message.EVENT_PARTY);
            return;
        }
        if (!states.enter(player, Activity.EVENT)) {
            messages.send(player, Message.EVENT_BUSY);
            return;
        }
        event.players.put(player.getUniqueId(), player.getName());
        event.active.add(player.getUniqueId());
        messages.send(player, Message.EVENT_JOINED, component("type", typeName(event.type)),
                placeholder("count", event.players.size()), placeholder("max", settings.get().maxPlayers()));
        publish();
    }

    /**
     * Leaves the event (also on /leave and on quit).
     *
     * @return {@code true} if nothing else has to happen (the player was only waiting); {@code false} if they were
     *     not in the event or are still in a fight or watching one (the caller ends that)
     */
    public boolean leave(Player player, boolean quietly) {
        Event event = current;
        if (event == null || !event.active.contains(player.getUniqueId())) {
            return false;
        }
        event.active.remove(player.getUniqueId());
        if (event.phase == Phase.SIGNUP) {
            event.players.remove(player.getUniqueId());
        }
        if (!quietly) {
            messages.send(player, Message.EVENT_LEFT, component("type", typeName(event.type)));
        }
        boolean waiting = states.is(player, Activity.EVENT);
        states.exit(player.getUniqueId(), Activity.EVENT);
        publish();
        if (event.phase == Phase.RUNNING) {
            checkLastStanding(event);
        }
        return waiting;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent quit) {
        leave(quit.getPlayer(), true);
    }

    /** {@code /event start}: begins now (host). */
    public void startNow(Player host) {
        Event event = current;
        if (event == null || event.phase != Phase.SIGNUP) {
            messages.send(host, Message.EVENT_NONE);
            return;
        }
        int min = Math.max(2, settings.get().minPlayers());
        if (event.players.size() < min) {
            messages.send(host, Message.EVENT_START_TOO_FEW, placeholder("count", event.players.size()),
                    placeholder("min", min));
            return;
        }
        messages.send(host, Message.EVENT_STARTED_EARLY, placeholder("players", event.players.size()));
        begin(event);
    }

    /** {@code /event cancel} (host): running fights go on as normal matches. */
    public void cancel(CommandSender sender) {
        Event event = current;
        if (event == null) {
            messages.send(sender, Message.EVENT_NONE);
            return;
        }
        current = null;
        live = null;
        for (Player player : Bukkit.getOnlinePlayers()) {
            messages.send(player, Message.EVENT_CANCELLED, component("type", typeName(event.type)),
                    placeholder("player", sender.getName()));
        }
        for (UUID player : event.players.keySet()) {
            states.exit(player, Activity.EVENT);
        }
    }

    /** {@code /event}: what is going on. */
    public void status(CommandSender sender) {
        Event event = current;
        if (event == null) {
            messages.send(sender, Message.EVENT_NONE);
        } else if (event.phase == Phase.SIGNUP) {
            messages.send(sender, Message.EVENT_STATUS_SIGNUP, component("type", typeName(event.type)),
                    formatted("kit", event.kit.kit().displayName()), placeholder("seconds", secondsLeft(event)),
                    placeholder("players", event.players.size()), placeholder("max", settings.get().maxPlayers()),
                    runCommand("join", "/event join"));
        } else {
            messages.send(sender, Message.EVENT_STATUS_RUNNING, component("type", typeName(event.type)),
                    formatted("kit", event.kit.kit().displayName()), placeholder("players", event.players.size()),
                    placeholder("left", event.active.size()));
        }
    }

    /** Whether a player takes part in the running event (for the leave item and /leave). */
    public boolean isIn(UUID player) {
        Event event = current;
        return event != null && event.active.contains(player);
    }

    // ─── Running ──────────────────────────────────────────────────────────────

    private void tick() {
        Event event = current;
        if (event == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (event.phase == Phase.SIGNUP) {
            int left = secondsLeft(event);
            if ((left <= 30 && event.reminded > 30) || (left <= 10 && event.reminded > 10)) {
                event.reminded = left;
                remind(event, left);
            }
            if (now >= event.signupEnds) {
                begin(event);
            }
            return;
        }
        resync(event);
        if (current != event) {
            return;
        }
        switch (event.type) {
            case TOURNAMENT -> startPlayable(event);
            case SUMO -> sumoTick(event, now);
            case KOTH -> kothTick(event);
        }
    }

    /**
     * Players still in the event who ended up idle in the lobby (e.g. after watching another match) wait for their
     * next fight again.
     */
    private void resync(Event event) {
        for (UUID id : List.copyOf(event.active)) {
            if (current != event) {
                return;
            }
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                event.active.remove(id);
                publish();
                checkLastStanding(event);
            } else if (!states.isBusy(player)) {
                states.enter(player, Activity.EVENT);
            }
        }
    }

    private void remind(Event event, int seconds) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!event.players.containsKey(player.getUniqueId())) {
                messages.send(player, Message.EVENT_REMINDER, component("type", typeName(event.type)),
                        placeholder("seconds", seconds), placeholder("players", event.players.size()),
                        runCommand("join", "/event join"));
            }
        }
    }

    private void begin(Event event) {
        int min = Math.max(2, settings.get().minPlayers());
        if (event.players.size() < min) {
            current = null;
            live = null;
            for (Player player : Bukkit.getOnlinePlayers()) {
                messages.send(player, Message.EVENT_TOO_FEW, component("type", typeName(event.type)),
                        placeholder("count", event.players.size()), placeholder("min", min));
            }
            event.players.keySet().forEach(player -> states.exit(player, Activity.EVENT));
            return;
        }
        event.phase = Phase.RUNNING;
        event.startedAt = System.currentTimeMillis();
        tellPlayers(event, Message.EVENT_STARTED, component("type", typeName(event.type)),
                placeholder("players", event.players.size()));
        switch (event.type) {
            case TOURNAMENT -> {
                event.bracket = Bracket.seed(seeded(event));
                for (Bracket.Match match : event.bracket.rounds().getFirst()) {
                    if (match.bye() && match.winner() != null) {
                        tell(match.winner().player(), Message.EVENT_BYE, component("round", roundName(event, match)));
                    }
                }
                startPlayable(event);
            }
            case SUMO -> event.nextFightAt = System.currentTimeMillis();
            case KOTH -> startKoth(event);
        }
        publish();
    }

    /** Best rating first in ranked kits (placed players), otherwise in random order. */
    private List<Bracket.Entrant> seeded(Event event) {
        List<Bracket.Entrant> entrants = new ArrayList<>();
        for (UUID player : event.active) {
            entrants.add(event.entrant(player));
        }
        Collections.shuffle(entrants);
        if (event.kit.kit().ranked()) {
            entrants.sort(Comparator.comparingInt((Bracket.Entrant entrant) -> {
                PlayerRating rating = ratings.rating(entrant.player(), event.kit.id());
                return rating != null && rating.isPlaced() ? -rating.displayRating() : 0;
            }));
        }
        return entrants;
    }

    // ─── Tournament ───────────────────────────────────────────────────────────

    /** Starts every pairing whose two players are free; players who left lose theirs. */
    private void startPlayable(Event event) {
        boolean changed = true;
        while (changed && current == event) {
            changed = false;
            for (Bracket.Match match : event.bracket.playable()) {
                if (event.byMatch.containsValue(match)) {
                    continue;
                }
                UUID first = match.first().player();
                UUID second = match.second().player();
                boolean firstIn = event.active.contains(first);
                boolean secondIn = event.active.contains(second);
                if (!firstIn || !secondIn) {
                    // A walkover: whoever is still here moves on.
                    decide(event, match, firstIn ? first : second, false);
                    changed = true;
                    break;
                }
                Player a = Bukkit.getPlayer(first);
                Player b = Bukkit.getPlayer(second);
                // Watching another fight: back to the lobby, the pairing starts once both wait again.
                for (Player player : new Player[] {a, b}) {
                    if (player != null && states.is(player, Activity.SPECTATE)) {
                        matches.stopSpectating(player, false);
                    }
                }
                if (a == null || b == null || !states.is(a, Activity.EVENT) || !states.is(b, Activity.EVENT)) {
                    continue;
                }
                MatchService.StartResult result = matches.start(List.of(List.of(a), List.of(b)), event.kit,
                        Match.Origin.EVENT, MatchMode.SOLO, false);
                if (noArena(result)) {
                    return;
                }
                Match started = result == MatchService.StartResult.STARTED ? matches.match(first) : null;
                if (started == null) {
                    continue;
                }
                event.byMatch.put(started.id(), match);
                if (event.announcedRound < match.round()) {
                    event.announcedRound = match.round();
                    long fights = event.bracket.rounds().get(match.round()).stream().filter(m -> !m.bye()).count();
                    tellPlayers(event, Message.EVENT_ROUND, component("round", roundName(event, match)),
                            placeholder("matches", fights));
                }
                messages.send(a, Message.EVENT_OPPONENT, placeholder("player", b.getName()),
                        component("round", roundName(event, match)));
                messages.send(b, Message.EVENT_OPPONENT, placeholder("player", a.getName()),
                        component("round", roundName(event, match)));
                publish();
            }
        }
    }

    /** Records a pairing's winner; the loser is out. */
    private void decide(Event event, Bracket.Match match, UUID winner, boolean fought) {
        UUID loser = match.first().player().equals(winner) ? match.second().player() : match.first().player();
        event.bracket.result(match, winner);
        if (event.active.remove(loser)) {
            tell(loser, Message.EVENT_ELIMINATED, component("type", typeName(event.type)));
        }
        if (fought) {
            tellPlayers(event, Message.EVENT_ADVANCED, placeholder("winner", event.players.get(winner)),
                    placeholder("loser", event.players.get(loser)));
        }
        event.bracket.champion().ifPresentOrElse(champion -> finish(event, champion.player()), () -> publish());
    }

    // ─── Sumo event ───────────────────────────────────────────────────────────

    private void sumoTick(Event event, long now) {
        Fight fight = event.current;
        if (fight != null) {
            // Let the others watch once the arena is ready.
            Match match = fight.matchId == null ? null : matches.match(fight.first.player());
            if (!fight.watched && match != null && match.arena() != null) {
                fight.watched = true;
                Player target = Bukkit.getPlayer(fight.first.player());
                for (UUID id : List.copyOf(event.active)) {
                    Player player = Bukkit.getPlayer(id);
                    if (player != null && target != null && states.is(player, Activity.EVENT)) {
                        matches.spectate(player, target);
                    }
                }
            }
            return;
        }
        if (now < event.nextFightAt || checkLastStanding(event)) {
            return;
        }
        List<Player> ready = new ArrayList<>();
        for (UUID id : event.active) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && states.is(player, Activity.EVENT)) {
                ready.add(player);
            }
        }
        if (ready.size() < 2) {
            return;
        }
        Collections.shuffle(ready);
        Player a = ready.get(0);
        Player b = ready.get(1);
        MatchService.StartResult result = matches.start(List.of(List.of(a), List.of(b)), event.kit, Match.Origin.EVENT,
                MatchMode.SOLO, false);
        if (noArena(result)) {
            return;
        }
        Match started = result == MatchService.StartResult.STARTED ? matches.match(a.getUniqueId()) : null;
        if (started == null) {
            event.nextFightAt = now + 5_000;
            return;
        }
        Fight next = new Fight(event.entrant(a.getUniqueId()), event.entrant(b.getUniqueId()));
        next.matchId = started.id();
        event.current = next;
        event.fights.add(next);
        tellPlayers(event, Message.EVENT_SUMO_FIGHT, placeholder("first", a.getName()), placeholder("second", b.getName()),
                placeholder("left", event.active.size()));
        publish();
    }

    // ─── King of the hill ─────────────────────────────────────────────────────

    private void startKoth(Event event) {
        List<List<Player>> teams = new ArrayList<>();
        for (UUID id : event.active) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && states.is(player, Activity.EVENT)) {
                teams.add(List.of(player));
            }
        }
        event.hill = new KingOfTheHill(event.target);
        if (teams.size() < 2) {
            finish(event, teams.isEmpty() ? null : teams.getFirst().getFirst().getUniqueId());
            return;
        }
        // Everyone on a ring around the hill: nobody starts on it.
        MatchService.StartResult result = matches.start(teams, event.kit, Match.Origin.EVENT, MatchMode.FFA, false,
                SpawnLayout.Shape.RING);
        Match started = result == MatchService.StartResult.STARTED ? matches.match(teams.getFirst().getFirst().getUniqueId())
                : null;
        if (started == null) {
            log.warn("The king of the hill match could not start (" + result + ")");
            cancel(Bukkit.getConsoleSender());
            return;
        }
        event.kothMatch = started.id();
    }

    private void kothTick(Event event) {
        Match match = event.kothMatch == null ? null : matchOf(event);
        if (match == null || match.arena() == null || match.state() != MatchState.FIGHTING) {
            return;
        }
        // The hill is the middle of the arena's spawns, at most half as wide as the ring the fighters start on.
        List<SpawnLayout.Point> spawns = new ArrayList<>();
        for (int i = 0; i < match.arena().spawnCount(); i++) {
            Location spawn = match.arena().spawn(i);
            spawns.add(new SpawnLayout.Point(spawn.getX(), spawn.getY(), spawn.getZ(), 0, 0));
        }
        SpawnLayout.Point center = SpawnLayout.center(spawns);
        double centerX = center.x();
        double centerY = center.y();
        double centerZ = center.z();
        if (!event.hillAnnounced) {
            event.hillAnnounced = true;
            forEachFighter(match, player -> messages.send(player, Message.EVENT_KOTH_HILL,
                    placeholder("x", (int) Math.floor(centerX)), placeholder("y", (int) Math.floor(centerY)),
                    placeholder("z", (int) Math.floor(centerZ)), placeholder("target", event.target)));
        }
        double radius = Math.max(1, Math.min(settings.get().kothRadius(), SpawnLayout.ringRadius(spawns) / 2));
        List<UUID> onHill = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player == null || !match.core().isStanding(participant.uuid())) {
                continue;
            }
            Location at = player.getLocation();
            double dx = at.getX() - centerX;
            double dz = at.getZ() - centerZ;
            if (dx * dx + dz * dz <= radius * radius && Math.abs(at.getY() - centerY) <= 4) {
                onHill.add(participant.uuid());
            }
        }
        Optional<UUID> winner = event.hill.second(onHill);
        Component status = onHill.isEmpty() ? messages.render(Message.EVENT_KOTH_FREE)
                : onHill.size() > 1 ? messages.render(Message.EVENT_KOTH_CONTESTED)
                : messages.render(Message.EVENT_KOTH_HOLDER, placeholder("player", event.players.get(onHill.getFirst())),
                        placeholder("points", event.hill.points(onHill.getFirst())), placeholder("target", event.target));
        forEachFighter(match, player -> player.sendActionBar(status));
        for (UUID spectator : match.spectators()) {
            Player player = Bukkit.getPlayer(spectator);
            if (player != null) {
                player.sendActionBar(status);
            }
        }
        publish();
        if (winner.isPresent()) {
            // The hill decides: everyone else is out, the match ends with the holder as winner.
            for (Match.Participant participant : List.copyOf(match.participants())) {
                Player player = Bukkit.getPlayer(participant.uuid());
                if (player != null && !participant.uuid().equals(winner.get())
                        && match.core().isStanding(participant.uuid())) {
                    matches.eliminate(match, player);
                }
            }
        }
    }

    /** The kit lost its arena (e.g. removed with a reload): nobody could fight, the event is called off. */
    private boolean noArena(MatchService.StartResult result) {
        if (result != MatchService.StartResult.NO_ARENA) {
            return false;
        }
        log.warn("The event was cancelled: its kit has no arena any more");
        cancel(Bukkit.getConsoleSender());
        return true;
    }

    private Match matchOf(Event event) {
        for (UUID id : event.players.keySet()) {
            Match match = matches.match(id);
            if (match != null && match.id().equals(event.kothMatch)) {
                return match;
            }
        }
        return null;
    }

    // ─── Match results ────────────────────────────────────────────────────────

    private void matchEnded(Match match, FinishedMatch finished) {
        Event event = current;
        if (event == null || match.origin() != Match.Origin.EVENT) {
            return;
        }
        UUID winner = null;
        for (FinishedMatch.PlayerResult player : finished.players()) {
            if (finished.winner() >= 0 && player.team() == finished.winner()) {
                winner = player.uuid();
            }
        }
        switch (event.type) {
            case TOURNAMENT -> {
                Bracket.Match pairing = event.byMatch.remove(match.id());
                if (pairing == null) {
                    return;
                }
                pairing.matchId(match.id());
                if (winner != null) {
                    decide(event, pairing, winner, true);
                } else {
                    drawn(event, pairing);
                }
            }
            case SUMO -> {
                Fight fight = event.current;
                if (fight == null || !match.id().equals(fight.matchId)) {
                    return;
                }
                event.current = null;
                event.nextFightAt = System.currentTimeMillis() + settings.get().sumoPause().toMillis() + 4_000;
                if (winner == null) {
                    event.fights.remove(fight);
                    tell(fight.first.player(), Message.EVENT_REPLAY);
                    tell(fight.second.player(), Message.EVENT_REPLAY);
                    return;
                }
                UUID loser = fight.first.player().equals(winner) ? fight.second.player() : fight.first.player();
                fight.winner = event.entrant(winner);
                if (event.active.remove(loser)) {
                    tell(loser, Message.EVENT_ELIMINATED, component("type", typeName(event.type)));
                }
                publish();
                checkLastStanding(event);
            }
            case KOTH -> {
                if (!match.id().equals(event.kothMatch)) {
                    return;
                }
                // A draw (time is up): whoever held the hill longest.
                finish(event, winner != null ? winner : longestOnTheHill(event));
            }
        }
    }

    /** A tournament pairing without a winner is played again; after three draws the better seed goes on. */
    private void drawn(Event event, Bracket.Match pairing) {
        int replays = event.replays.merge(pairing, 1, Integer::sum);
        if (replays >= 3) {
            decide(event, pairing, pairing.first().player(), true);
        } else {
            tell(pairing.first().player(), Message.EVENT_REPLAY);
            tell(pairing.second().player(), Message.EVENT_REPLAY);
            publish();
        }
    }

    private static UUID longestOnTheHill(Event event) {
        return event.hill == null ? null : event.hill.points().entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse(null);
    }

    /**
     * After a fight the players are back in the lobby: those still in the event wait for their next one. A fight still
     * open here ended without a result (its arena never got ready, see {@link MatchService#onCleanup}).
     */
    private void matchCleaned(Match match) {
        Event event = current;
        if (event == null || match.origin() != Match.Origin.EVENT) {
            return;
        }
        for (UUID id : List.copyOf(event.active)) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && !states.isBusy(player)) {
                states.enter(player, Activity.EVENT);
            }
        }
        switch (event.type) {
            case TOURNAMENT -> {
                Bracket.Match pairing = event.byMatch.remove(match.id());
                if (pairing != null) {
                    drawn(event, pairing);
                }
            }
            case SUMO -> {
                Fight fight = event.current;
                if (fight != null && match.id().equals(fight.matchId)) {
                    event.current = null;
                    event.fights.remove(fight);
                    event.nextFightAt = System.currentTimeMillis() + settings.get().sumoPause().toMillis();
                    publish();
                }
            }
            case KOTH -> {
                if (match.id().equals(event.kothMatch)) {
                    finish(event, longestOnTheHill(event));
                }
            }
        }
    }

    /** One player left in a Sumo event (or everyone else gave up): they win. */
    private boolean checkLastStanding(Event event) {
        if (current != event || event.phase != Phase.RUNNING || event.active.size() > 1 || event.type == Type.KOTH
                && event.kothMatch != null) {
            return false;
        }
        if (event.type == Type.TOURNAMENT) {
            // Walkovers are handled by the bracket.
            startPlayable(event);
            return current != event;
        }
        if (event.current != null) {
            return false;
        }
        finish(event, event.active.isEmpty() ? null : event.active.iterator().next());
        return true;
    }

    private void finish(Event event, UUID winner) {
        if (current != event) {
            return;
        }
        current = null;
        String winnerName = winner == null ? null : event.players.get(winner);
        WebModel.EventDetail detail = detail(event, "finished", winner, System.currentTimeMillis());
        live = null;
        if (winner != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                messages.send(player, Message.EVENT_WON, component("type", typeName(event.type)),
                        placeholder("player", winnerName), formatted("kit", event.kit.kit().displayName()));
            }
            tell(winner, Message.EVENT_CHAMPION);
        }
        for (UUID player : event.players.keySet()) {
            states.exit(player, Activity.EVENT);
        }
        repository.save(new EventRepository.StoredEvent(event.id, event.type.id(), event.kit.id(), event.host,
                event.startedAt, System.currentTimeMillis(), event.players.size(), winner, winnerName,
                GSON.toJson(detail))).whenComplete((ignored, error) -> {
                    if (error != null) {
                        log.error("Could not store the event " + event.id, error);
                    }
                });
        log.info("The " + event.type.id() + " " + event.id + " ended, winner: " + (winnerName == null ? "-" : winnerName));
    }

    // ─── Web snapshot ─────────────────────────────────────────────────────────

    private void publish() {
        Event event = current;
        live = event == null ? null : detail(event, event.phase == Phase.SIGNUP ? "signup" : "running", null, null);
    }

    /** The event as the web pages show it (and as it is stored). */
    private WebModel.EventDetail detail(Event event, String status, UUID winner, Long endedAt) {
        List<List<WebModel.EventMatch>> rounds = new ArrayList<>();
        if (event.bracket != null) {
            for (List<Bracket.Match> round : event.bracket.rounds()) {
                List<WebModel.EventMatch> list = new ArrayList<>();
                for (Bracket.Match match : round) {
                    String running = event.byMatch.entrySet().stream().filter(entry -> entry.getValue() == match)
                            .map(Map.Entry::getKey).findFirst().orElse(null);
                    list.add(new WebModel.EventMatch(ref(match.first()), ref(match.second()), ref(match.winner()),
                            match.matchId() != null ? match.matchId() : running, match.bye(),
                            running != null));
                }
                rounds.add(list);
            }
        }
        List<WebModel.EventMatch> fights = new ArrayList<>();
        for (Fight fight : event.fights) {
            fights.add(new WebModel.EventMatch(ref(fight.first), ref(fight.second), ref(fight.winner), fight.matchId,
                    false, fight == event.current));
        }
        List<WebModel.EventScore> points = new ArrayList<>();
        if (event.hill != null) {
            event.hill.points().entrySet().stream().sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed())
                    .forEach(entry -> points.add(new WebModel.EventScore(new WebModel.PlayerRef(entry.getKey().toString(),
                            event.players.getOrDefault(entry.getKey(), "?")), entry.getValue())));
        }
        List<WebModel.PlayerRef> players = event.players.entrySet().stream()
                .map(entry -> new WebModel.PlayerRef(entry.getKey().toString(), entry.getValue())).toList();
        WebModel.EventSummary summary = new WebModel.EventSummary(event.id, event.type.id(), event.kit.id(), event.host,
                status, event.players.size(), event.active.size(),
                winner == null ? null : new WebModel.PlayerRef(winner.toString(), event.players.get(winner)),
                event.startedAt == 0 ? null : event.startedAt, endedAt);
        return new WebModel.EventDetail(summary, players, rounds, fights, points,
                event.type == Type.KOTH ? event.target : null);
    }

    private static WebModel.PlayerRef ref(Bracket.Entrant entrant) {
        return entrant == null ? null : new WebModel.PlayerRef(entrant.player().toString(), entrant.name());
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    /** The name of a type for messages. */
    public Component typeName(Type type) {
        return messages.render(switch (type) {
            case TOURNAMENT -> Message.EVENT_TYPE_TOURNAMENT;
            case SUMO -> Message.EVENT_TYPE_SUMO;
            case KOTH -> Message.EVENT_TYPE_KOTH;
        });
    }

    private Component roundName(Event event, Bracket.Match match) {
        int left = event.bracket.roundsLeft(match);
        return switch (left) {
            case 0 -> messages.render(Message.EVENT_ROUND_FINAL);
            case 1 -> messages.render(Message.EVENT_ROUND_SEMI);
            case 2 -> messages.render(Message.EVENT_ROUND_QUARTER);
            default -> messages.render(Message.EVENT_ROUND_OF, placeholder("count", 1 << (left + 1)));
        };
    }

    private int secondsLeft(Event event) {
        return (int) Math.max(0, (event.signupEnds - System.currentTimeMillis() + 999) / 1000);
    }

    private void tell(UUID player, Message message, TagResolver... placeholders) {
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            messages.send(online, message, placeholders);
        }
    }

    /** Everyone who is still in the event. */
    private void tellPlayers(Event event, Message message, TagResolver... placeholders) {
        for (UUID player : event.active) {
            tell(player, message, placeholders);
        }
    }

    private static void forEachFighter(Match match, Consumer<Player> action) {
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player != null && !participant.hasLeft()) {
                action.accept(player);
            }
        }
    }
}
