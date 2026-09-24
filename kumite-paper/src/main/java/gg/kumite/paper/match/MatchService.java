package gg.kumite.paper.match;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.arena.ArenaPool;
import gg.kumite.core.arena.Box;
import gg.kumite.core.kit.KnockbackProfile;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.EndReason;
import gg.kumite.core.match.MatchCore.Outcome;
import gg.kumite.core.match.MatchState;
import gg.kumite.core.scheduler.Scheduler;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.core.util.Ulid;
import gg.kumite.paper.arena.ArenaInstance;
import gg.kumite.paper.arena.ArenaService;
import gg.kumite.paper.arena.LoadedArena;
import gg.kumite.paper.config.MatchSettings;
import gg.kumite.paper.kit.KitLayoutService;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.lobby.LobbyService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.LegacyCombat;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.MatchRecord;
import gg.kumite.paper.storage.MatchRepository;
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
        PLAYER_BUSY,
        PLAYER_OFFLINE
    }

    /** Result of {@link #spectate}. */
    public enum SpectateResult {
        STARTED,
        NOT_IN_MATCH,
        BUSY
    }

    private static final int RECENT_MATCHES = 200;
    private static final int SPECTATOR_MARGIN = 24;

    private final Plugin plugin;
    private final ArenaService arenas;
    private final KitService kits;
    private final KitLayoutService layouts;
    private final PlayerStateService states;
    private final LobbyService lobby;
    private final MessageService messages;
    private final MatchRepository repository;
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

    public MatchService(Plugin plugin, ArenaService arenas, KitService kits, KitLayoutService layouts,
                        PlayerStateService states, LobbyService lobby, MessageService messages,
                        MatchRepository repository, PaperScheduler scheduler, Supplier<MatchSettings> settings,
                        KumiteLogger log) {
        this.plugin = plugin;
        this.arenas = arenas;
        this.kits = kits;
        this.layouts = layouts;
        this.states = states;
        this.lobby = lobby;
        this.messages = messages;
        this.repository = repository;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
        this.summary = new MatchSummary(messages, settings);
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

    /** Players currently in matches of a kit. */
    public int playersInMatches(String kitId) {
        int count = 0;
        for (Match match : matches.values()) {
            if (match.kit().id().equals(kitId)) {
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

    // ─── Start ────────────────────────────────────────────────────────────────

    /**
     * Starts a 1v1 match. The players must be online and either idle or in a queue.
     */
    public StartResult start(Player first, Player second, LoadedKit kit, Match.Origin origin) {
        for (Player player : List.of(first, second)) {
            if (!player.isOnline()) {
                return StartResult.PLAYER_OFFLINE;
            }
            if (states.isBusy(player) && !states.is(player, Activity.QUEUE)) {
                return StartResult.PLAYER_BUSY;
            }
        }
        LoadedArena arena = pickArena(kit).orElse(null);
        if (arena == null) {
            return StartResult.NO_ARENA;
        }
        long now = System.currentTimeMillis();
        Match match = new Match(Ulid.next(now, ThreadLocalRandom.current()), kit, arena.id(), origin,
                List.of(List.of(first), List.of(second)), now);
        matches.put(match.id(), match);
        for (Player player : List.of(first, second)) {
            byPlayer.put(player.getUniqueId(), match);
            if (!states.transfer(player, Activity.QUEUE, Activity.MATCH)) {
                states.enter(player, Activity.MATCH);
            }
        }
        messages.send(first, Message.MATCH_FOUND, placeholder("opponent", second.getName()),
                formatted("kit", kit.kit().displayName()));
        messages.send(second, Message.MATCH_FOUND, placeholder("opponent", first.getName()),
                formatted("kit", kit.kit().displayName()));
        log.debug(DebugCategory.GENERAL, () -> "Match " + match.id() + ": " + first.getName() + " vs "
                + second.getName() + " · " + kit.id() + " · " + arena.id());

        CompletableFuture<ArenaInstance> instance = arenas.acquire(arena.id());
        if (!instance.isDone()) {
            // No ready copy: one is being built (a few ticks).
            forEachFighter(match, player -> messages.send(player, Message.MATCH_PREPARING,
                    formatted("kit", kit.kit().displayName())));
        }
        instance.whenComplete((ready, error) -> arenaReady(match, ready, error));
        return StartResult.STARTED;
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
        startRound(match);
    }

    private void startRound(Match match) {
        match.clearPlacedBlocks();
        for (Match.Participant participant : match.participants()) {
            Player player = Bukkit.getPlayer(participant.uuid());
            if (player == null || participant.hasLeft()) {
                continue;
            }
            equip(player, match);
            player.teleportAsync(match.arena().spawn(participant.team()));
        }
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
        ItemStack[] items = layouts.layout(player.getUniqueId(), kit).map(kit::arranged).orElseGet(kit::contents);
        player.getInventory().setContents(items);
        if (kit.kit().rules().legacyCombat()) {
            LegacyCombat.enable(player);
        }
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
            }
        }
        FinishedMatch finished = finished(match, over, endedAt);
        recent.put(match.id(), finished);
        store(match, over, endedAt);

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

    private FinishedMatch finished(Match match, Outcome.MatchOver over, long endedAt) {
        List<FinishedMatch.PlayerResult> players = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            players.add(new FinishedMatch.PlayerResult(participant.uuid(), participant.name(), participant.team(),
                    participant.finalItems() == null ? -1 : participant.finalHealth(),
                    participant.finalItems() == null ? -1 : participant.finalFood(),
                    participant.stats().summary(), participant.finalItems()));
        }
        String arenaName = arenas.arena(match.arenaId()).map(arena -> arena.definition().displayName())
                .orElse(match.arenaId());
        return new FinishedMatch(match.id(), match.kit().id(), match.kit().kit().displayName(), arenaName,
                duration(match, endedAt), over.reason(), over.winner(), match.score(), players);
    }

    private static long duration(Match match, long endedAt) {
        return match.fightStartedAt() == 0 ? 0 : endedAt - match.fightStartedAt();
    }

    private void store(Match match, Outcome.MatchOver over, long endedAt) {
        List<MatchRecord.Participant> players = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            players.add(new MatchRecord.Participant(participant.uuid(), participant.name(), participant.team(),
                    null, null, participant.stats().summary(), participant.finalHealth(),
                    serialize(participant.finalItems())));
        }
        long startedAt = match.fightStartedAt() == 0 ? match.createdAt() : match.fightStartedAt();
        MatchRecord record = new MatchRecord(match.id(), match.kit().id(), match.arenaId(), false, null,
                startedAt, endedAt, over.isDraw() ? null : over.winner(), over.reason(), players);
        repository.save(record).whenComplete((ignored, error) -> {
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

    /** Lets a player watch the match of {@code target}: invisible to the fighters, no interaction. */
    public SpectateResult spectate(Player spectator, Player target) {
        Match match = byPlayer.get(target.getUniqueId());
        if (match == null || match.arena() == null || match.state() == MatchState.CLEANUP) {
            return SpectateResult.NOT_IN_MATCH;
        }
        if (!states.enter(spectator, Activity.SPECTATE)) {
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
