package gg.kumite.paper.match;

import static gg.kumite.paper.message.MessageService.component;
import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.api.event.MatchEndEvent;
import gg.kumite.api.event.MatchStartEvent;
import gg.kumite.api.event.RatingChangeEvent;
import gg.kumite.core.arena.ArenaPool;
import gg.kumite.core.arena.Box;
import gg.kumite.core.kit.KnockbackProfile;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.EndReason;
import gg.kumite.core.match.MatchCore.Outcome;
import gg.kumite.core.match.MatchMode;
import gg.kumite.core.match.MatchState;
import gg.kumite.core.match.SpawnLayout;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.rating.RatingCalculator;
import gg.kumite.core.scheduler.Scheduler;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.core.stats.KitStats;
import gg.kumite.core.util.Ulid;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.arena.ArenaInstance;
import gg.kumite.paper.arena.ArenaService;
import gg.kumite.paper.arena.LoadedArena;
import gg.kumite.paper.config.MatchSettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.kit.Loadouts;
import gg.kumite.paper.lobby.LobbyService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.SettingsService;
import gg.kumite.paper.ranked.LeaderboardService;
import gg.kumite.paper.ranked.RankedDisplay;
import gg.kumite.paper.ranked.RatingService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.MatchRecord;
import gg.kumite.paper.storage.MatchRepository;
import gg.kumite.paper.storage.MatchResult;
import gg.kumite.paper.storage.Season;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Runs matches: picks and prepares the arena, puts the players in, counts down, tracks rounds and ends the match –
 * by victory, forfeit, timeout or abort – with a summary, a stored record and everyone back in the lobby.
 * Every path ends in {@link #cleanup}, which always releases the arena instance. Main thread only.
 */
public final class MatchService {

    /** Result of trying to start a match. */
    public enum StartResult {
        STARTED,
        NO_ARENA,
        NO_SEASON,
        PLAYER_BUSY,
        PLAYER_OFFLINE
    }

    /** Result of {@link #spectate}. */
    public enum SpectateResult {
        STARTED,
        NOT_IN_MATCH,
        /** A fighter turned off "allow spectators". */
        NOT_ALLOWED,
        BUSY
    }

    private static final int RECENT_MATCHES = 200;
    private static final int SPECTATOR_MARGIN = 24;

    private final Plugin plugin;
    private final ArenaService arenas;
    private final KitService kits;
    private final Loadouts loadouts;
    private final SettingsService playerSettings;
    private final PlayerStateService states;
    private final LobbyService lobby;
    private final MessageService messages;
    private final MatchRepository repository;
    private final RatingService ratings;
    private final SeasonService seasons;
    private final LeaderboardService leaderboards;
    private final RankedDisplay display;
    private final PaperScheduler scheduler;
    private final Supplier<MatchSettings> settings;
    private final KumiteLogger log;
    private final MatchSummary summary;
    private final Map<String, Match> matches = new LinkedHashMap<>();
    private final Map<UUID, Match> byPlayer = new HashMap<>();
    private final Map<UUID, Match> bySpectator = new HashMap<>();
    private final Map<String, FinishedMatch> recent = new LinkedHashMap<>(16, 0.75f, false) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, FinishedMatch> eldest) {
            return size() > RECENT_MATCHES;
        }
    };
    private TaskHandle ticker;
    private boolean shuttingDown;

    public MatchService(Plugin plugin, ArenaService arenas, KitService kits, Loadouts loadouts,
                        SettingsService playerSettings, PlayerStateService states, LobbyService lobby, MessageService messages,
                        MatchRepository repository, RatingService ratings, SeasonService seasons,
                        LeaderboardService leaderboards, RankedDisplay display, PaperScheduler scheduler,
                        Supplier<MatchSettings> settings, KumiteLogger log) {
        this.plugin = plugin;
        this.arenas = arenas;
        this.kits = kits;
        this.loadouts = loadouts;
        this.playerSettings = playerSettings;
        this.states = states;
        this.lobby = lobby;
        this.messages = messages;
        this.repository = repository;
        this.ratings = ratings;
        this.seasons = seasons;
        this.leaderboards = leaderboards;
        this.display = display;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
        this.summary = new MatchSummary(messages, settings, display);
    }

    /** Registers the quit handlers and starts the timeout check. */
    public void start() {
        states.onInterrupt(Activity.MATCH, (player, activity) -> leave(player, true));
        states.onInterrupt(Activity.SPECTATE, (player, activity) -> stopSpectating(player, true));
        ticker = scheduler.runSyncTimer(this::checkTimeouts, 10, 10);
    }

    // ─── Queries ──────────────────────────────────────────────────────────────

    /** The match a player fights in, or {@code null}. Hot path for listeners. */
    public Match match(UUID player) {
        return byPlayer.get(player);
    }

    /** The match a player watches, or {@code null}. */
    public Match spectating(UUID player) {
        return bySpectator.get(player);
    }

    /** Whether the player's match is decided and they only wait to return to the lobby. */
    public boolean isFinishing(UUID player) {
        Match match = byPlayer.get(player);
        return match != null && (match.state() == MatchState.ENDING || match.state() == MatchState.CLEANUP);
    }

    public Collection<Match> matches() {
        return Collections.unmodifiableCollection(matches.values());
    }

    /** Players currently in ranked or unranked matches of a kit. */
    /** Fighters in matches of a kit and mode (e.g. unranked 1v1). */
    public int playersInMatches(String kitId, MatchMode mode, boolean ranked) {
        int count = 0;
        for (Match match : matches.values()) {
            if (match.kit().id().equals(kitId) && match.mode() == mode && match.isRanked() == ranked) {
                for (Match.Participant participant : match.participants()) {
                    if (!participant.hasLeft()) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    public KnockbackProfile knockback(Match match) {
        return kits.knockback(match.kit().kit().rules().knockback());
    }

    /** Whether at least one arena fits the kit's arena tags. */
    public boolean hasArenaFor(LoadedKit kit) {
        return !arenasFor(kit).isEmpty();
    }

    /** A finished match that is still in memory. */
    public Optional<FinishedMatch> recent(String id) {
        return Optional.ofNullable(recent.get(id));
    }

    private List<LoadedArena> arenasFor(LoadedKit kit) {
        return arenas.arenas().stream()
                .filter(arena -> arena.definition().spawns().size() >= 2)
                .filter(arena -> !Collections.disjoint(arena.definition().tags(), kit.kit().arenaTags()))
                .toList();
    }

    /** A random fitting arena, preferring arenas with a ready copy (instant start). */
    private Optional<LoadedArena> pickArena(LoadedKit kit) {
        List<LoadedArena> candidates = arenasFor(kit);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        List<LoadedArena> ready = candidates.stream()
                .filter(arena -> arenas.count(arena.id(), ArenaPool.State.READY) > 0)
                .toList();
        List<LoadedArena> pool = ready.isEmpty() ? candidates : ready;
        return Optional.of(pool.get(ThreadLocalRandom.current().nextInt(pool.size())));
    }

    // ─── Hooks ────────────────────────────────────────────────────────────────

    private final List<java.util.function.Consumer<Match>> roundListeners = new ArrayList<>();
    private final List<java.util.function.Consumer<Match>> cleanupListeners = new ArrayList<>();
    private final List<java.util.function.BiConsumer<Match, FinishedMatch>> endListeners = new ArrayList<>();

    /** Runs when a round begins, after the players were placed (bots place themselves here). */
    public void onRoundStart(java.util.function.Consumer<Match> listener) {
        roundListeners.add(listener);
    }

    private java.util.function.ToDoubleFunction<UUID> botHealth = bot -> 0;

    /** Where the health of a bot comes from (for the summary at the end). */
    public void botHealth(java.util.function.ToDoubleFunction<UUID> health) {
        this.botHealth = health;
    }

    /** Runs once when a match is cleaned up (bots are removed here). */
    public void onCleanup(java.util.function.Consumer<Match> listener) {
        cleanupListeners.add(listener);
    }

    /** Runs on the main thread when a match is decided (every mode, also aborted matches), before the cleanup. */
    public void onEnd(java.util.function.BiConsumer<Match, FinishedMatch> listener) {
        endListeners.add(listener);
    }

    // ─── Start ────────────────────────────────────────────────────────────────

    /**
     * Starts a fight against a practice bot: the player against a bot participant that {@link #onRoundStart}
     * listeners bring into the arena. Never ranked, never stored.
     *
     * @param rematch command of the rematch button
     */
    public StartResult startBot(Player player, LoadedKit kit, UUID bot, String botName, String rematch) {
        if (!player.isOnline()) {
            return StartResult.PLAYER_OFFLINE;
        }
        if (states.isBusy(player)) {
            return StartResult.PLAYER_BUSY;
        }
        LoadedArena arena = pickArena(kit).orElse(null);
        if (arena == null) {
            return StartResult.NO_ARENA;
        }
        long now = System.currentTimeMillis();
        Map<UUID, String> names = new LinkedHashMap<>();
        names.put(player.getUniqueId(), player.getName());
        names.put(bot, botName);
        Match match = new Match(Ulid.next(now, ThreadLocalRandom.current()), kit, arena.id(), Match.Origin.BOT,
                MatchMode.BOT, null, List.of(List.of(player.getUniqueId()), List.of(bot)), names, now);
        match.markBot(bot);
        match.rematchCommand(rematch);
        matches.put(match.id(), match);
        byPlayer.put(player.getUniqueId(), match);
        states.enter(player, Activity.MATCH);
        messages.send(player, Message.MATCH_FOUND_BOT, placeholder("opponent", botName),
                formatted("kit", kit.kit().displayName()));
        log.debug(DebugCategory.GENERAL, () -> "Bot match " + match.id() + ": " + player.getName() + " vs " + botName
                + " · " + kit.id() + " · " + arena.id());
        CompletableFuture<ArenaInstance> instance = arenas.acquire(arena.id());
        if (!instance.isDone()) {
            messages.send(player, Message.MATCH_PREPARING, formatted("kit", kit.kit().displayName()));
        }
        instance.whenComplete((ready, error) -> arenaReady(match, ready, error));
        return StartResult.STARTED;
    }

    /** A bot lost the round (killed, fell off). */
    public void eliminateBot(Match match, UUID bot, double health) {
        Match.Participant participant = match.participant(bot);
        if (participant == null || match.state() != MatchState.FIGHTING || !match.core().isStanding(bot)) {
            return;
        }
        participant.captureVirtual(0);
        match.recordDefeat(bot, System.currentTimeMillis());
        handle(match, match.core().eliminate(bot));
    }

    /**
     * Starts a 1v1 match. The players must be online and either idle or in a queue. Ranked matches need an active
     * season; the players' ratings at this moment are what the result is calculated from.
     */
    public StartResult start(Player first, Player second, LoadedKit kit, Match.Origin origin, boolean ranked) {
        return start(List.of(List.of(first), List.of(second)), kit, origin, MatchMode.SOLO, ranked);
    }

    /**
     * Starts a match of any teams: 1v1, 2v2, party against party, a split party or a free for all (every player a
     * team of one). All players must be online and either idle or in a queue. Only 1v1 matches can be ranked.
     */
    public StartResult start(List<List<Player>> teams, LoadedKit kit, Match.Origin origin, MatchMode mode,
                             boolean ranked) {
        return start(teams, kit, origin, mode, ranked, SpawnLayout.Shape.LINE);
    }

    /** Like {@link #start(List, LoadedKit, Match.Origin, MatchMode, boolean)} with a shape for a free for all. */
    public StartResult start(List<List<Player>> teams, LoadedKit kit, Match.Origin origin, MatchMode mode,
                             boolean ranked, SpawnLayout.Shape shape) {
        boolean rankedMatch = ranked && mode == MatchMode.SOLO;
        Season season = seasons.active().orElse(null);
        if (rankedMatch && season == null) {
            return StartResult.NO_SEASON;
        }
        List<Player> everyone = teams.stream().flatMap(List::stream).toList();
        for (Player player : everyone) {
            if (!player.isOnline()) {
                return StartResult.PLAYER_OFFLINE;
            }
            if (states.isBusy(player) && !states.is(player, Activity.QUEUE) && !states.is(player, Activity.EVENT)) {
                return StartResult.PLAYER_BUSY;
            }
        }
        LoadedArena arena = pickArena(kit).orElse(null);
        if (arena == null) {
            return StartResult.NO_ARENA;
        }
        long now = System.currentTimeMillis();
        Match.Ranked rankedDetails = null;
        if (rankedMatch) {
            Map<UUID, PlayerRating> current = new HashMap<>();
            everyone.forEach(player -> current.put(player.getUniqueId(), ratings.rating(player.getUniqueId(), kit.id())));
            rankedDetails = new Match.Ranked(season.id(), current);
        }
        Match match = new Match(Ulid.next(now, ThreadLocalRandom.current()), kit, arena.id(), origin, mode,
                rankedDetails, teams, now);
        match.spawnShape(shape);
        matches.put(match.id(), match);
        for (Player player : everyone) {
            byPlayer.put(player.getUniqueId(), match);
            if (!states.transfer(player, Activity.QUEUE, Activity.MATCH)
                    && !states.transfer(player, Activity.EVENT, Activity.MATCH)) {
                states.enter(player, Activity.MATCH);
            }
        }
        announce(match);
        log.debug(DebugCategory.GENERAL, () -> "Match " + match.id() + " (" + mode.id() + "): "
                + String.join(" vs ", teams.stream().map(team -> String.join(" + ",
                team.stream().map(Player::getName).toList())).toList()) + " · " + kit.id() + " · " + arena.id());

        CompletableFuture<ArenaInstance> instance = arenas.acquire(arena.id());
        if (!instance.isDone()) {
            // No ready copy: one is being built (a few ticks).
            forEachFighter(match, player -> messages.send(player, Message.MATCH_PREPARING,
                    formatted("kit", kit.kit().displayName())));
        }
        instance.whenComplete((ready, error) -> arenaReady(match, ready, error));
        return StartResult.STARTED;
    }

    /** Tells every fighter who they play with and against. */
    private void announce(Match match) {
        TagResolver kit = formatted("kit", match.kit().kit().displayName());
        TagResolver mode = component("mode", messages.render(modeLabel(match.mode())));
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player == null) {
                continue;
            }
            List<String> mates = new ArrayList<>();
            List<Match.Participant> opponents = new ArrayList<>();
            for (Match.Participant other : match.participants()) {
                if (other == participant) {
                    continue;
                }
                if (other.team() == participant.team()) {
                    mates.add(other.name());
                } else {
                    opponents.add(other);
                }
            }
            if (match.mode() == MatchMode.FFA) {
                messages.send(player, Message.MATCH_FOUND_FFA, kit, mode,
                        placeholder("players", match.participants().size()));
            } else if (match.mode() != MatchMode.SOLO) {
                messages.send(player, Message.MATCH_FOUND_TEAM, kit, mode,
                        placeholder("team", mates.isEmpty() ? "-" : String.join(", ", mates)),
                        placeholder("opponents", String.join(", ", opponents.stream().map(Match.Participant::name).toList())));
            } else if (!match.isRanked()) {
                messages.send(player, Message.MATCH_FOUND, placeholder("opponent", opponents.getFirst().name()), kit);
            } else {
                PlayerRating rating = match.ranked().ratings().get(opponents.getFirst().uuid());
                messages.send(player, Message.MATCH_FOUND_RANKED, placeholder("opponent", opponents.getFirst().name()),
                        kit, component("standing", display.standing(rating, java.util.OptionalInt.empty())));
            }
        }
    }

    /** The name of a match mode (menus, announcements, the scoreboard). */
    public static Message modeLabel(MatchMode mode) {
        return switch (mode) {
            case SOLO -> Message.MODE_SOLO;
            case DUO -> Message.MODE_DUO;
            case PARTY -> Message.MODE_PARTY;
            case SPLIT -> Message.MODE_SPLIT;
            case FFA -> Message.MODE_FFA;
            case BOT -> Message.MODE_BOT;
        };
    }

    private void arenaReady(Match match, ArenaInstance instance, Throwable error) {
        if (error != null) {
            Throwable cause = error.getCause() != null ? error.getCause() : error;
            log.warn("Match " + match.id() + " could not get an instance of arena " + match.arenaId() + ": "
                    + cause.getMessage());
            forEachFighter(match, player -> messages.send(player, Message.MATCH_ARENA_UNAVAILABLE));
            // Never started: no result, no record.
            match.core().abort();
            cleanup(match);
            return;
        }
        if (matches.get(match.id()) != match || match.state() != MatchState.PREPARING) {
            // Someone left while the arena was prepared and the match is already over.
            arenas.release(instance);
            return;
        }
        match.arena(instance);
        placeFighters(match, instance);
        if (match.mode() != MatchMode.BOT) {
            Bukkit.getPluginManager().callEvent(new MatchStartEvent(match.id(), match.kit().id(), match.arenaId(),
                    match.isRanked(), match.core().teams()));
        }
        startRound(match);
    }

    /** Gives every fighter an own start position: team mates side by side, a free for all spread out. */
    private void placeFighters(Match match, ArenaInstance instance) {
        List<SpawnLayout.Point> spawns = new ArrayList<>();
        for (int i = 0; i < instance.spawnCount(); i++) {
            Location spawn = instance.spawn(i);
            spawns.add(new SpawnLayout.Point(spawn.getX(), spawn.getY(), spawn.getZ(), spawn.getYaw(), spawn.getPitch()));
        }
        List<List<UUID>> teams = match.core().teams();
        List<List<SpawnLayout.Point>> layout = SpawnLayout.layout(spawns, teams.stream().map(List::size).toList(),
                match.spawnShape());
        for (int team = 0; team < teams.size(); team++) {
            for (int i = 0; i < teams.get(team).size(); i++) {
                SpawnLayout.Point point = layout.get(team).get(i);
                match.participant(teams.get(team).get(i)).spawn(new Location(instance.world(), point.x(), point.y(),
                        point.z(), point.yaw(), point.pitch()));
            }
        }
    }

    private void startRound(Match match) {
        match.clearPlacedBlocks();
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player == null || participant.hasLeft()) {
                continue;
            }
            equip(player, match);
            player.teleportAsync(match.spawnOf(participant.uuid()));
        }
        roundListeners.forEach(listener -> listener.accept(match));
        match.core().startCountdown();
        int seconds = settings.get().countdown();
        if (seconds <= 0) {
            fight(match);
            return;
        }
        int[] remaining = {seconds};
        match.timer(scheduler.runSyncTimer(() -> {
            if (match.state() != MatchState.COUNTDOWN) {
                match.cancelTimer();
                return;
            }
            if (remaining[0] > 0) {
                broadcast(match, Message.MATCH_COUNTDOWN, placeholder("seconds", remaining[0]),
                        placeholder("round", match.core().round()));
                remaining[0]--;
            } else {
                match.cancelTimer();
                fight(match);
            }
        }, 1, 20));
    }

    /** Fresh state plus the kit (in the player's own layout) and the kit's combat rules. */
    private void equip(Player player, Match match) {
        LoadedKit kit = match.kit();
        lobby.reset(player);
        player.setGameMode(GameMode.SURVIVAL);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setSaturation(20f);
        ItemStack[] items = loadouts.items(player.getUniqueId(), kit);
        player.getInventory().setContents(items);
    }

    private void fight(Match match) {
        match.core().startFight();
        match.fightStarted(System.currentTimeMillis());
        broadcast(match, Message.MATCH_START, placeholder("round", match.core().round()));
    }

    // ─── During the fight ─────────────────────────────────────────────────────

    /**
     * A fighter lost the round (lethal damage, fell out of the arena). They watch the rest of the round as a
     * spectator.
     */
    public void eliminate(Match match, Player player) {
        Match.Participant participant = match.participant(player.getUniqueId());
        if (participant == null || match.state() != MatchState.FIGHTING || !match.core().isStanding(player.getUniqueId())) {
            return;
        }
        participant.capture(player, true);
        match.recordDefeat(player.getUniqueId(), System.currentTimeMillis());
        Outcome outcome = match.core().eliminate(player.getUniqueId());
        if (!player.isDead()) {
            ghost(player);
        }
        handle(match, outcome);
    }

    /** A defeated player waiting for the round or match to end. */
    void ghost(Player player) {
        player.clearActivePotionEffects();
        player.setFireTicks(0);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        player.setHealth(maxHealth == null ? 20.0 : maxHealth.getValue());
        player.setGameMode(GameMode.SPECTATOR);
    }

    private void checkTimeouts() {
        long now = System.currentTimeMillis();
        for (Match match : List.copyOf(matches.values())) {
            if (match.state() == MatchState.FIGHTING && now >= match.deadline()) {
                handle(match, match.core().timeout());
            }
        }
    }

    private void handle(Match match, Outcome outcome) {
        switch (outcome) {
            case Outcome.Continue ignored -> {
            }
            case Outcome.RoundWon won -> roundWon(match, won);
            case Outcome.MatchOver over -> end(match, over);
        }
    }

    private void roundWon(Match match, Outcome.RoundWon won) {
        broadcast(match, Message.MATCH_ROUND_WON, placeholder("winner", teamNames(match, won.team())),
                placeholder("round", won.round()), placeholder("score", match.score()));
        match.timer(scheduler.runSyncLater(() -> {
            if (!isRunning(match)) {
                return;
            }
            arenas.restore(match.arena()).whenComplete((ignored, error) -> {
                if (error != null) {
                    log.error("Restoring the arena of match " + match.id() + " between rounds failed", error);
                }
                if (isRunning(match) && match.state() == MatchState.PREPARING) {
                    startRound(match);
                }
            });
        }, Scheduler.toTicks(settings.get().roundDelay())));
    }

    // ─── Leaving ──────────────────────────────────────────────────────────────

    /**
     * A fighter leaves (quit or /leave). Before the match is decided this is a forfeit.
     *
     * @param quitting the player is disconnecting (teleport immediately)
     * @return {@code false} if the player is not in a match
     */
    public boolean leave(Player player, boolean quitting) {
        Match match = byPlayer.remove(player.getUniqueId());
        if (match == null) {
            return false;
        }
        states.exit(player.getUniqueId(), Activity.MATCH);
        Match.Participant participant = match.participant(player.getUniqueId());
        boolean decided = match.state() == MatchState.ENDING || match.state() == MatchState.CLEANUP;
        if (!decided) {
            if (match.core().isStanding(player.getUniqueId())) {
                participant.capture(player, true);
            }
            participant.markLeft();
            for (Match.Participant other : match.participants()) {
                Player online = Bukkit.getPlayer(other.uuid());
                if (online != null && !other.uuid().equals(player.getUniqueId()) && !other.hasLeft()) {
                    messages.send(online, Message.MATCH_OPPONENT_LEFT, placeholder("player", player.getName()));
                }
            }
            if (!quitting) {
                messages.send(player, Message.MATCH_LEFT);
            }
        } else {
            participant.markLeft();
        }
        showSpectators(match, player);
        if (quitting) {
            lobby.sendNow(player);
        } else {
            lobby.send(player);
        }
        if (!decided) {
            handle(match, match.core().leave(player.getUniqueId()));
        }
        return true;
    }

    // ─── End ──────────────────────────────────────────────────────────────────

    private void end(Match match, Outcome.MatchOver over) {
        match.cancelTimer();
        long endedAt = System.currentTimeMillis();
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player != null && !participant.hasLeft() && match.core().isStanding(participant.uuid())) {
                participant.capture(player, false);
            } else if (match.isBot(participant.uuid()) && match.core().isStanding(participant.uuid())) {
                participant.captureVirtual(botHealth.applyAsDouble(participant.uuid()));
            }
        }
        Map<UUID, RatingService.Change> changes = rate(match, over, endedAt);
        FinishedMatch finished = finished(match, over, endedAt, changes);
        recent.put(match.id(), finished);
        if (match.mode() != MatchMode.BOT) {
            store(match, over, endedAt, changes);
        }

        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player == null) {
                continue;
            }
            if (!participant.hasLeft()) {
                messages.send(player, endMessage(over, participant.team()));
            }
            player.sendMessage(summary.render(finished, player.getUniqueId(), true));
        }
        for (UUID spectator : match.spectators()) {
            Player player = Bukkit.getPlayer(spectator);
            if (player != null) {
                messages.send(player, over.isDraw() ? endMessage(over, -1) : Message.MATCH_END_SPECTATOR,
                        placeholder("winner", finished.winnerNames()));
                player.sendMessage(summary.render(finished, spectator, false));
            }
        }
        celebrate(match, changes);
        if (match.mode() != MatchMode.BOT) {
            fireEndEvents(match, over, finished, changes);
        }
        for (java.util.function.BiConsumer<Match, FinishedMatch> listener : endListeners) {
            try {
                listener.accept(match, finished);
            } catch (RuntimeException e) {
                log.error("A match end listener failed for match " + match.id(), e);
            }
        }
        log.debug(DebugCategory.GENERAL, () -> "Match " + match.id() + " ended: " + over.reason().id()
                + (over.isDraw() ? "" : ", winner " + finished.winnerNames()));
        if (shuttingDown) {
            cleanup(match);
        } else {
            match.timer(scheduler.runSyncLater(() -> cleanup(match), Scheduler.toTicks(settings.get().endDelay())));
        }
    }

    private static Message endMessage(Outcome.MatchOver over, int team) {
        if (over.reason() == EndReason.ABORTED) {
            return Message.MATCH_END_ABORTED;
        }
        if (over.isDraw()) {
            return Message.MATCH_END_DRAW;
        }
        return over.winner() == team ? Message.MATCH_END_VICTORY : Message.MATCH_END_DEFEAT;
    }

    /** Ranked 1v1 matches with a result change both ratings; aborted matches change nothing. */
    private Map<UUID, RatingService.Change> rate(Match match, Outcome.MatchOver over, long now) {
        List<Match.Participant> players = List.copyOf(match.participants());
        if (!match.isRanked() || over.reason() == EndReason.ABORTED || players.size() != 2) {
            return Map.of();
        }
        Match.Participant first = players.get(0);
        Match.Participant second = players.get(1);
        RatingCalculator.Score score = over.isDraw() ? RatingCalculator.Score.DRAW
                : over.winner() == first.team() ? RatingCalculator.Score.WIN : RatingCalculator.Score.LOSS;
        Match.Ranked ranked = match.ranked();
        RatingService.Change[] changes = ratings.rate(ranked.season(), match.kit().id(), first.uuid(),
                ranked.ratings().get(first.uuid()), second.uuid(), ranked.ratings().get(second.uuid()), score, now);
        leaderboards.changed(ranked.season(), match.kit().id());
        return Map.of(first.uuid(), changes[0], second.uuid(), changes[1]);
    }

    private FinishedMatch finished(Match match, Outcome.MatchOver over, long endedAt,
                                   Map<UUID, RatingService.Change> changes) {
        List<FinishedMatch.PlayerResult> players = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            RatingService.Change change = changes.get(participant.uuid());
            FinishedMatch.RatingLine line = change == null ? null : new FinishedMatch.RatingLine(
                    change.before().displayRating(), change.after().displayRating(), change.after().placementsLeft(),
                    change.beltAfter(), change.before().isPlaced()
                    && ratings.belts().isPromotion(change.beltBefore(), change.beltAfter()),
                    change.justPlaced(), change.factor());
            players.add(new FinishedMatch.PlayerResult(participant.uuid(), participant.name(), participant.team(),
                    participant.finalItems() == null ? -1 : participant.finalHealth(),
                    participant.finalItems() == null ? -1 : participant.finalFood(),
                    participant.stats().summary(), participant.finalItems(), line));
        }
        String arenaName = arenas.arena(match.arenaId()).map(arena -> arena.definition().displayName())
                .orElse(match.arenaId());
        return new FinishedMatch(match.id(), match.kit().id(), match.kit().kit().displayName(), arenaName,
                duration(match, endedAt), over.reason(), over.winner(), match.score(), match.isRanked(), players,
                match.rematchCommand(), match.mode() != MatchMode.BOT);
    }

    /** Titles for a new belt or the end of the placements, shown after the "Yame!" title. */
    private void celebrate(Match match, Map<UUID, RatingService.Change> changes) {
        for (RatingService.Change change : changes.values()) {
            Player player = Bukkit.getPlayer(change.player());
            if (player == null) {
                continue;
            }
            Message message;
            if (change.justPlaced()) {
                message = Message.RANKED_PLACED;
            } else if (change.before().isPlaced() && ratings.belts().isPromotion(change.beltBefore(), change.beltAfter())) {
                message = Message.RANKED_PROMOTED;
            } else {
                continue;
            }
            scheduler.runForEntityLater(player, () -> messages.send(player, message,
                    component("belt", display.belt(change.beltAfter())),
                    placeholder("rating", change.after().displayRating()),
                    formatted("kit", match.kit().kit().displayName())), null, 40);
        }
    }

    private void fireEndEvents(Match match, Outcome.MatchOver over, FinishedMatch finished,
                               Map<UUID, RatingService.Change> changes) {
        for (RatingService.Change change : changes.values()) {
            Bukkit.getPluginManager().callEvent(new RatingChangeEvent(change.player(), match.kit().id(),
                    match.ranked().season(), change.before().displayRating(), change.after().displayRating(),
                    change.beltBefore().name(), change.beltAfter().name(), change.after().placementsLeft(), match.id()));
        }
        List<UUID> winners = new ArrayList<>();
        List<UUID> losers = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            (!over.isDraw() && participant.team() == over.winner() ? winners : losers).add(participant.uuid());
        }
        Bukkit.getPluginManager().callEvent(new MatchEndEvent(match.id(), match.kit().id(), match.isRanked(),
                MatchEndEvent.Result.valueOf(over.reason().name()), winners, losers, finished.durationMillis()));
    }

    private static long duration(Match match, long endedAt) {
        return match.fightStartedAt() == 0 ? 0 : endedAt - match.fightStartedAt();
    }

    private void store(Match match, Outcome.MatchOver over, long endedAt, Map<UUID, RatingService.Change> changes) {
        List<MatchRecord.Participant> players = new ArrayList<>();
        List<MatchResult.RatingWrite> ratingWrites = new ArrayList<>();
        List<MatchResult.StatsWrite> statsWrites = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            RatingService.Change change = changes.get(participant.uuid());
            players.add(new MatchRecord.Participant(participant.uuid(), participant.name(), participant.team(),
                    change == null ? null : change.before().displayRating(),
                    change == null ? null : change.after().displayRating(),
                    participant.stats().summary(), participant.finalHealth(), serialize(participant.finalItems())));
            if (change != null) {
                ratingWrites.add(new MatchResult.RatingWrite(participant.uuid(), match.kit().id(),
                        match.ranked().season(), change.after()));
            }
            if (over.reason() != EndReason.ABORTED) {
                KitStats.Result result = over.isDraw() ? KitStats.Result.DRAW
                        : participant.team() == over.winner() ? KitStats.Result.WIN : KitStats.Result.LOSS;
                statsWrites.add(new MatchResult.StatsWrite(participant.uuid(), match.kit().id(), result,
                        participant.kills(), participant.deaths()));
                ratings.recordStats(participant.uuid(), match.kit().id(), result, participant.kills(),
                        participant.deaths());
            }
        }
        long startedAt = match.fightStartedAt() == 0 ? match.createdAt() : match.fightStartedAt();
        MatchRecord record = new MatchRecord(match.id(), match.kit().id(), match.arenaId(), match.isRanked(),
                match.mode(), match.isRanked() ? match.ranked().season() : null, startedAt, endedAt,
                over.isDraw() ? null : over.winner(), over.reason(), players);
        repository.save(new MatchResult(record, ratingWrites, statsWrites)).whenComplete((ignored, error) -> {
            if (error != null) {
                log.error("Could not store match " + match.id(), error);
            } else {
                log.debug(DebugCategory.STORAGE, () -> "Stored match " + match.id());
            }
        });
    }

    static byte[] serialize(ItemStack[] items) {
        if (items == null) {
            return null;
        }
        return ItemStack.serializeItemsAsBytes(Arrays.stream(items)
                .map(item -> item == null ? ItemStack.empty() : item)
                .toArray(ItemStack[]::new));
    }

    /** Everyone back to the lobby, arena instance back to the pool. Every match ends here exactly once. */
    private void cleanup(Match match) {
        if (matches.get(match.id()) != match) {
            return;
        }
        match.cancelTimer();
        if (match.state() == MatchState.ENDING) {
            match.core().beginCleanup();
        }
        for (Match.Participant participant : match.participants()) {
            if (byPlayer.get(participant.uuid()) != match) {
                continue;
            }
            byPlayer.remove(participant.uuid());
            states.exit(participant.uuid(), Activity.MATCH);
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player != null) {
                showSpectators(match, player);
                if (shuttingDown) {
                    lobby.sendNow(player);
                } else {
                    lobby.send(player);
                }
            }
        }
        for (UUID spectator : List.copyOf(match.spectators())) {
            Player player = Bukkit.getPlayer(spectator);
            if (player != null) {
                stopSpectating(player, shuttingDown);
            }
        }
        matches.remove(match.id());
        cleanupListeners.forEach(listener -> listener.accept(match));
        if (match.arena() != null && !shuttingDown) {
            ArenaInstance instance = match.arena();
            arenas.release(instance).whenComplete((report, error) -> {
                if (error == null) {
                    log.debug(DebugCategory.ARENAS, () -> "Match " + match.id() + ": slot #" + instance.slot()
                            + " reset in " + report.elapsedMillis() + " ms");
                }
            });
        }
        if (match.state() == MatchState.CLEANUP) {
            match.core().finish();
        }
    }

    /** Server stop: abort every running match (recorded as aborted) and send everyone to the lobby. */
    public void shutdown() {
        shuttingDown = true;
        if (ticker != null) {
            ticker.cancel();
        }
        for (Match match : List.copyOf(matches.values())) {
            Outcome outcome = match.core().abort();
            if (outcome instanceof Outcome.MatchOver over) {
                end(match, over);
            } else {
                cleanup(match);
            }
        }
    }

    // ─── Spectators ───────────────────────────────────────────────────────────

    /**
     * Lets a player watch the match of {@code target}: invisible to the fighters, no interaction. Only if every
     * fighter allows spectators (admins may always watch).
     */
    public SpectateResult spectate(Player spectator, Player target) {
        Match match = byPlayer.get(target.getUniqueId());
        if (match == null || match.arena() == null || match.state() == MatchState.CLEANUP) {
            return SpectateResult.NOT_IN_MATCH;
        }
        boolean allowed = spectator.hasPermission(Permissions.ADMIN) || match.participants().stream()
                .allMatch(participant -> playerSettings.get(participant.uuid()).allowSpectators());
        if (!allowed) {
            return SpectateResult.NOT_ALLOWED;
        }
        // Event players waiting for their turn may watch the running fight.
        if (!states.enter(spectator, Activity.SPECTATE) && !states.transfer(spectator, Activity.EVENT, Activity.SPECTATE)) {
            return SpectateResult.BUSY;
        }
        match.spectators().add(spectator.getUniqueId());
        bySpectator.put(spectator.getUniqueId(), match);
        lobby.reset(spectator);
        spectator.setGameMode(GameMode.SPECTATOR);
        forEachFighter(match, fighter -> fighter.hidePlayer(plugin, spectator));
        Location view = target.getWorld() == match.arena().world() ? target.getLocation() : match.arena().spawn(0);
        spectator.teleportAsync(view);
        messages.send(spectator, Message.SPECTATE_STARTED, placeholder("player", target.getName()),
                formatted("kit", match.kit().kit().displayName()));
        return SpectateResult.STARTED;
    }

    /**
     * Ends spectating.
     *
     * @param now teleport immediately (quit, shutdown)
     * @return {@code false} if the player was not spectating
     */
    public boolean stopSpectating(Player spectator, boolean now) {
        Match match = bySpectator.remove(spectator.getUniqueId());
        if (match == null) {
            return false;
        }
        match.spectators().remove(spectator.getUniqueId());
        states.exit(spectator.getUniqueId(), Activity.SPECTATE);
        forEachFighter(match, fighter -> fighter.showPlayer(plugin, spectator));
        if (now) {
            lobby.sendNow(spectator);
        } else {
            lobby.send(spectator);
            messages.send(spectator, Message.SPECTATE_ENDED);
        }
        return true;
    }

    /** Area a spectator may fly in. */
    Box spectatorArea(Match match) {
        return match.arena().bounds().expand(SPECTATOR_MARGIN);
    }

    private void showSpectators(Match match, Player fighter) {
        for (UUID spectator : match.spectators()) {
            Player player = Bukkit.getPlayer(spectator);
            if (player != null) {
                fighter.showPlayer(plugin, player);
            }
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private boolean isRunning(Match match) {
        MatchState state = match.state();
        return matches.get(match.id()) == match
                && state != MatchState.ENDING && state != MatchState.CLEANUP && state != MatchState.FINISHED;
    }

    private String teamNames(Match match, int team) {
        return String.join(", ", match.participants().stream().filter(participant -> participant.team() == team)
                .map(Match.Participant::name).toList());
    }

    private void forEachFighter(Match match, java.util.function.Consumer<Player> action) {
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player != null && !participant.hasLeft()) {
                action.accept(player);
            }
        }
    }

    /** Sends a message to the fighters still in the match and to its spectators. */
    private void broadcast(Match match, Message message, TagResolver... placeholders) {
        forEachFighter(match, player -> messages.send(player, message, placeholders));
        for (UUID spectator : match.spectators()) {
            Player player = Bukkit.getPlayer(spectator);
            if (player != null) {
                messages.send(player, message, placeholders);
            }
        }
    }
}
