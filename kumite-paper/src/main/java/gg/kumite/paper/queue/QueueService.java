package gg.kumite.paper.queue;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.api.event.QueueJoinEvent;
import gg.kumite.api.event.QueueLeaveEvent;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.MatchMode;
import gg.kumite.core.party.Party;
import gg.kumite.core.queue.RankedQueue;
import gg.kumite.core.queue.TeamQueue;
import gg.kumite.core.queue.UnrankedQueue;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.config.MatchSettings;
import gg.kumite.paper.config.RankedSettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerStateService.Activity;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.ranked.RankedDisplay;
import gg.kumite.paper.ranked.RatingService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.Season;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The queues per kit: unranked 1v1 (paired immediately), ranked 1v1 (paired by rating, the search range widening
 * while players wait) and 2v2 (single players and duos of a party, never ranked).
 */
public final class QueueService {

    /** The kinds of queues. */
    public enum Type {
        UNRANKED,
        RANKED,
        /** 2v2: alone or as a party of two. */
        DUO
    }

    /** Where a player is queued. */
    public record Queued(String kit, Type type, long joinedAt) {

        public boolean ranked() {
            return type == Type.RANKED;
        }
    }

    /** Players waiting and fighting in one queue, for other threads (placeholders). */
    public record Counts(int queued, int fighting) {
    }

    private final UnrankedQueue unranked = new UnrankedQueue();
    private final TeamQueue duos = new TeamQueue(2);
    private final RankedQueue ranked;
    private final PartyService parties;
    private final KitService kits;
    private final MatchService matches;
    private final RatingService ratings;
    private final SeasonService seasons;
    private final RankedDisplay display;
    private final PlayerStateService states;
    private final MessageService messages;
    private final MenuLayouts menus;
    private final PaperScheduler scheduler;
    private final Supplier<MatchSettings> settings;
    private final Supplier<RankedSettings> rankedSettings;
    private final KumiteLogger log;
    private final Set<QueueMenu> openMenus = new HashSet<>();
    private final Set<UUID> loadingRatings = new HashSet<>();
    private volatile Map<String, Counts> counts = Map.of();
    private TaskHandle ticker;
    private TaskHandle matchmaker;

    public QueueService(KitService kits, MatchService matches, RatingService ratings, SeasonService seasons,
                        RankedDisplay display, PlayerStateService states, PartyService parties,
                        MessageService messages, MenuLayouts menus, PaperScheduler scheduler,
                        Supplier<MatchSettings> settings, Supplier<RankedSettings> rankedSettings, KumiteLogger log) {
        this.kits = kits;
        this.parties = parties;
        this.matches = matches;
        this.ratings = ratings;
        this.seasons = seasons;
        this.display = display;
        this.states = states;
        this.messages = messages;
        this.menus = menus;
        this.scheduler = scheduler;
        this.settings = settings;
        this.rankedSettings = rankedSettings;
        this.log = log;
        this.ranked = new RankedQueue(rankedSettings.get().window());
    }

    /** Registers the quit handler, the once-per-second update and the ranked matchmaking. */
    public void start() {
        states.onInterrupt(Activity.QUEUE, (player, activity) -> remove(player, QueueLeaveEvent.Reason.DISCONNECTED));
        ticker = scheduler.runSyncTimer(this::tick, 20, 20);
        matchmaker = scheduler.runSyncTimer(this::matchRanked, 10, 10);
        seasons.onChange(this::seasonChanged);
    }

    /** Applies ranked.yml after a reload. */
    public void apply() {
        ranked.window(rankedSettings.get().window());
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
        if (matchmaker != null) {
            matchmaker.cancel();
        }
    }

    // ─── Menus ────────────────────────────────────────────────────────────────

    /** Opens the kit selection of the unranked or ranked queue. */
    public void openMenu(Player player, boolean rankedMenu) {
        openMenu(player, rankedMenu ? Type.RANKED : Type.UNRANKED);
    }

    /** Opens the kit selection of a queue. */
    public void openMenu(Player player, Type type) {
        if (!checkParty(player, type)) {
            return;
        }
        boolean rankedMenu = type == Type.RANKED;
        if (rankedMenu && !checkRankedAccess(player)) {
            return;
        }
        List<LoadedKit> shown = kits.kits().stream().filter(kit -> !rankedMenu || kit.kit().ranked()).toList();
        if (shown.isEmpty()) {
            messages.send(player, rankedMenu ? Message.RANKED_NO_KITS : Message.QUEUE_NO_KITS);
            return;
        }
        if (rankedMenu && !ratings.isLoaded(player.getUniqueId())) {
            ratings.load(player.getUniqueId());
        }
        String menu = switch (type) {
            case UNRANKED -> "queue";
            case RANKED -> "ranked";
            case DUO -> "2v2";
        };
        new QueueMenu(this, shown, messages, menus.get(menu), display, ratings, player, type,
                seasons.active().map(Season::name).orElse("-")).open(player);
    }

    /**
     * Party members can't queue alone; a party of two queues for 2v2 through its leader.
     *
     * @return whether the player may use the queue
     */
    private boolean checkParty(Player player, Type type) {
        Party party = parties.party(player).orElse(null);
        if (party == null) {
            return true;
        }
        if (type != Type.DUO) {
            messages.send(player, Message.PARTY_BLOCKS_SOLO);
            return false;
        }
        if (!party.isLeader(player.getUniqueId())) {
            messages.send(player, Message.PARTY_NOT_LEADER);
            return false;
        }
        if (party.size() != 2) {
            messages.send(player, Message.PARTY_DUO_SIZE, placeholder("size", party.size()));
            return false;
        }
        return true;
    }

    void menuOpened(QueueMenu menu) {
        openMenus.add(menu);
    }

    void menuClosed(QueueMenu menu) {
        openMenus.remove(menu);
    }

    // ─── Joining and leaving ──────────────────────────────────────────────────

    /** Joins the unranked or ranked 1v1 queue of a kit. */
    public void join(Player player, LoadedKit kit, boolean rankedQueue) {
        join(player, kit, rankedQueue ? Type.RANKED : Type.UNRANKED);
    }

    /**
     * Joins a kit's queue. Choosing the queue one is already in leaves it instead; another queue switches.
     */
    public void join(Player player, LoadedKit kit, Type type) {
        if (!checkParty(player, type)) {
            return;
        }
        if (type == Type.DUO) {
            joinDuo(player, kit);
            return;
        }
        boolean rankedQueue = type == Type.RANKED;
        UUID id = player.getUniqueId();
        Optional<Queued> current = queued(id);
        if (current.isPresent()) {
            if (current.get().kit().equals(kit.id()) && current.get().type() == type) {
                leave(player);
                return;
            }
            remove(player, QueueLeaveEvent.Reason.LEFT);
        } else if (states.isBusy(player)) {
            messages.send(player, Message.GENERAL_BUSY);
            return;
        }
        if (rankedQueue && !checkRanked(player, kit)) {
            return;
        }
        int limit = settings.get().pingLimit();
        if (limit > 0 && player.getPing() > limit && !player.hasPermission(Permissions.BYPASS_PING_LIMIT)) {
            messages.send(player, Message.QUEUE_PING_TOO_HIGH, placeholder("ping", player.getPing()),
                    placeholder("limit", limit));
            return;
        }
        if (!matches.hasArenaFor(kit)) {
            messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            return;
        }
        if (rankedQueue && !ratings.isLoaded(id)) {
            // Ratings are loaded on join; if that is still running, join as soon as they are there.
            if (loadingRatings.add(id)) {
                messages.send(player, Message.RANKED_LOADING);
                ratings.load(id).whenComplete((ignored, error) -> scheduler.runSync(() -> {
                    loadingRatings.remove(id);
                    if (player.isOnline() && ratings.isLoaded(id)) {
                        join(player, kit, true);
                    }
                }));
            }
            return;
        }
        QueueJoinEvent event = new QueueJoinEvent(player, kit.id(), rankedQueue);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }
        states.enter(player, Activity.QUEUE);
        long now = System.currentTimeMillis();
        if (rankedQueue) {
            PlayerRating rating = ratings.rating(id, kit.id());
            RankedSettings rankedConfig = rankedSettings.get();
            int extraRange = (int) Math.round(Math.max(0, rating.deviation() - rankedConfig.rules().minDeviation())
                    * rankedConfig.uncertaintyShare());
            ranked.join(id, kit.id(), rating.displayRating(), extraRange, now);
            messages.send(player, Message.QUEUE_RANKED_JOINED, formatted("kit", kit.kit().displayName()));
        } else {
            Optional<UnrankedQueue.Pair> pair = unranked.join(id, kit.id(), now);
            messages.send(player, Message.QUEUE_JOINED, formatted("kit", kit.kit().displayName()));
            pair.ifPresent(this::pairUnranked);
        }
        log.debug(DebugCategory.GENERAL, () -> player.getName() + " joined the " + (rankedQueue ? "ranked " : "")
                + kit.id() + " queue");
        refreshMenus();
    }

    private boolean checkRankedAccess(Player player) {
        if (!player.hasPermission(Permissions.QUEUE_RANKED)) {
            messages.send(player, Message.RANKED_NO_PERMISSION);
            return false;
        }
        if (seasons.active().isEmpty()) {
            messages.send(player, Message.RANKED_NO_SEASON);
            return false;
        }
        return true;
    }

    private boolean checkRanked(Player player, LoadedKit kit) {
        if (!checkRankedAccess(player)) {
            return false;
        }
        if (!kit.kit().ranked()) {
            messages.send(player, Message.RANKED_NOT_RANKED_KIT, formatted("kit", kit.kit().displayName()));
            return false;
        }
        return true;
    }

    /**
     * Leaves the queue on purpose.
     *
     * @return {@code false} if the player was not queued
     */
    public boolean leave(Player player) {
        Optional<Queued> entry = queued(player.getUniqueId());
        if (entry.isEmpty()) {
            return false;
        }
        remove(player, QueueLeaveEvent.Reason.LEFT);
        String kitName = kits.kit(entry.get().kit()).map(kit -> kit.kit().displayName()).orElse(entry.get().kit());
        messages.send(player, Message.QUEUE_LEFT, formatted("kit", kitName));
        refreshMenus();
        return true;
    }

    private void remove(Player player, QueueLeaveEvent.Reason reason) {
        UUID id = player.getUniqueId();
        Optional<Queued> entry = queued(id);
        if (entry.isEmpty()) {
            return;
        }
        if (entry.get().type() == Type.DUO) {
            removeGroup(player, reason);
            return;
        }
        unranked.leave(id);
        ranked.leave(id);
        if (reason != QueueLeaveEvent.Reason.MATCHED) {
            states.exit(id, Activity.QUEUE);
        }
        Bukkit.getPluginManager().callEvent(new QueueLeaveEvent(player, entry.get().kit(), entry.get().ranked(), reason));
    }

    // ─── 2v2 ──────────────────────────────────────────────────────────────────

    /** Joins the 2v2 queue alone, or with the whole party of two (leader only, checked before). */
    private void joinDuo(Player player, LoadedKit kit) {
        UUID id = player.getUniqueId();
        Optional<Queued> current = queued(id);
        if (current.isPresent()) {
            if (current.get().kit().equals(kit.id()) && current.get().type() == Type.DUO) {
                leave(player);
                return;
            }
            remove(player, QueueLeaveEvent.Reason.LEFT);
        }
        Party party = parties.party(player).orElse(null);
        List<Player> group = party == null ? List.of(player) : parties.online(party);
        if (party != null && group.size() != 2) {
            messages.send(player, Message.PARTY_DUO_SIZE, placeholder("size", group.size()));
            return;
        }
        List<String> busy = new ArrayList<>();
        for (Player member : group) {
            if (states.isBusy(member)) {
                busy.add(member.getName());
            }
        }
        if (!busy.isEmpty()) {
            if (party == null) {
                messages.send(player, Message.GENERAL_BUSY);
            } else {
                messages.send(player, Message.PARTY_MEMBERS_BUSY, placeholder("players", String.join(", ", busy)));
            }
            return;
        }
        int limit = settings.get().pingLimit();
        for (Player member : group) {
            if (limit > 0 && member.getPing() > limit && !member.hasPermission(Permissions.BYPASS_PING_LIMIT)) {
                messages.send(player, Message.QUEUE_PING_TOO_HIGH, placeholder("ping", member.getPing()),
                        placeholder("limit", limit));
                return;
            }
        }
        if (!matches.hasArenaFor(kit)) {
            messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            return;
        }
        for (Player member : group) {
            QueueJoinEvent event = new QueueJoinEvent(member, kit.id(), false);
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return;
            }
        }
        group.forEach(member -> states.enter(member, Activity.QUEUE));
        UUID groupId = party == null ? id : party.id();
        Optional<TeamQueue.Match> match = duos.join(groupId, group.stream().map(Player::getUniqueId).toList(), kit.id(),
                System.currentTimeMillis());
        for (Player member : group) {
            messages.send(member, Message.QUEUE_DUO_JOINED, formatted("kit", kit.kit().displayName()),
                    placeholder("partner", group.size() == 2 ? otherName(group, member) : "-"));
        }
        log.debug(DebugCategory.GENERAL, () -> String.join(" + ", group.stream().map(Player::getName).toList())
                + " joined the 2v2 " + kit.id() + " queue");
        match.ifPresent(found -> startDuoMatch(found, kit));
        refreshMenus();
    }

    private static String otherName(List<Player> group, Player member) {
        return group.stream().filter(other -> !other.equals(member)).findFirst().map(Player::getName).orElse("-");
    }

    /** Removes a player's whole 2v2 group (a partner leaving takes the party out of the queue). */
    private void removeGroup(Player player, QueueLeaveEvent.Reason reason) {
        TeamQueue.Group group = duos.leave(player.getUniqueId()).orElse(null);
        if (group == null) {
            return;
        }
        for (UUID member : group.members()) {
            if (reason != QueueLeaveEvent.Reason.MATCHED) {
                states.exit(member, Activity.QUEUE);
            }
            Player online = Bukkit.getPlayer(member);
            if (online == null) {
                continue;
            }
            if (!online.equals(player) && reason != QueueLeaveEvent.Reason.MATCHED) {
                messages.send(online, Message.QUEUE_DUO_PARTNER_LEFT, placeholder("player", player.getName()));
            }
            Bukkit.getPluginManager().callEvent(new QueueLeaveEvent(online, group.kit(), false,
                    online.equals(player) ? reason : QueueLeaveEvent.Reason.LEFT));
        }
        refreshMenus();
    }

    /** A party changed: a waiting 2v2 group of that party no longer matches it. */
    public void partyChanged(UUID player) {
        TeamQueue.Group group = duos.groupOf(player).orElse(null);
        if (group == null || group.members().size() < 2) {
            return;
        }
        Party party = parties.party(player).orElse(null);
        if (party == null || !party.id().equals(group.id()) || !party.members().containsAll(group.members())
                || party.size() != group.members().size()) {
            Player online = Bukkit.getPlayer(player);
            if (online != null) {
                removeGroup(online, QueueLeaveEvent.Reason.LEFT);
            } else {
                duos.leave(player);
                group.members().forEach(member -> states.exit(member, Activity.QUEUE));
            }
        }
    }

    private void startDuoMatch(TeamQueue.Match found, LoadedKit kit) {
        List<Player> first = online(found.firstPlayers());
        List<Player> second = online(found.secondPlayers());
        if (first.size() != found.firstPlayers().size() || second.size() != found.secondPlayers().size()) {
            // Should not happen (quits leave the queue): put the complete groups back, release the rest.
            for (TeamQueue.Group group : concat(found.first(), found.second())) {
                if (online(group.members()).size() == group.members().size()) {
                    duos.join(group.id(), group.members(), group.kit(), group.joinedAt());
                } else {
                    group.members().forEach(member -> states.exit(member, Activity.QUEUE));
                }
            }
            return;
        }
        for (Player player : concat(first, second)) {
            Bukkit.getPluginManager().callEvent(new QueueLeaveEvent(player, kit.id(), false,
                    QueueLeaveEvent.Reason.MATCHED));
        }
        MatchService.StartResult result = matches.start(List.of(first, second), kit, Match.Origin.QUEUE, MatchMode.DUO,
                false);
        if (result != MatchService.StartResult.STARTED) {
            for (Player player : concat(first, second)) {
                states.exit(player.getUniqueId(), Activity.QUEUE);
                messages.send(player, Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            }
        }
        refreshMenus();
    }

    private static List<Player> online(List<UUID> players) {
        List<Player> result = new ArrayList<>();
        for (UUID id : players) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                result.add(player);
            }
        }
        return result;
    }

    private static <T> List<T> concat(List<T> first, List<T> second) {
        List<T> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    // ─── Pairing ──────────────────────────────────────────────────────────────

    private void pairUnranked(UnrankedQueue.Pair pair) {
        Player first = Bukkit.getPlayer(pair.first().player());
        Player second = Bukkit.getPlayer(pair.second().player());
        LoadedKit kit = kits.kit(pair.first().kit()).orElse(null);
        if (first == null || second == null || kit == null) {
            // Should not happen (quits leave the queue); put whoever is still here back in front.
            for (UnrankedQueue.Entry entry : List.of(pair.first(), pair.second())) {
                if (Bukkit.getPlayer(entry.player()) != null && kit != null) {
                    unranked.requeue(entry);
                } else {
                    states.exit(entry.player(), Activity.QUEUE);
                }
            }
            return;
        }
        startMatch(first, second, kit, false);
    }

    private void matchRanked() {
        long now = System.currentTimeMillis();
        for (RankedQueue.Pair pair : ranked.match(now, (a, b) -> ratings.canMeet(a, b, now))) {
            Player first = Bukkit.getPlayer(pair.first().player());
            Player second = Bukkit.getPlayer(pair.second().player());
            LoadedKit kit = kits.kit(pair.first().kit()).orElse(null);
            if (first == null || second == null || kit == null) {
                for (RankedQueue.Entry entry : List.of(pair.first(), pair.second())) {
                    if (Bukkit.getPlayer(entry.player()) != null && kit != null) {
                        ranked.join(entry.player(), entry.kit(), entry.rating(), entry.extraRange(), entry.joinedAt());
                    } else {
                        states.exit(entry.player(), Activity.QUEUE);
                    }
                }
                continue;
            }
            startMatch(first, second, kit, true);
        }
    }

    private void startMatch(Player first, Player second, LoadedKit kit, boolean rankedMatch) {
        for (Player player : List.of(first, second)) {
            Bukkit.getPluginManager().callEvent(new QueueLeaveEvent(player, kit.id(), rankedMatch,
                    QueueLeaveEvent.Reason.MATCHED));
        }
        MatchService.StartResult result = matches.start(first, second, kit, Match.Origin.QUEUE, rankedMatch);
        if (result != MatchService.StartResult.STARTED) {
            for (Player player : List.of(first, second)) {
                states.exit(player.getUniqueId(), Activity.QUEUE);
                messages.send(player, result == MatchService.StartResult.NO_SEASON ? Message.RANKED_NO_SEASON
                        : Message.MATCH_NO_ARENA, formatted("kit", kit.kit().displayName()));
            }
        }
        refreshMenus();
    }

    /** A season ended or started: ranked players search again with their new ratings (or stop, between seasons). */
    private void seasonChanged() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            queued(player.getUniqueId()).filter(Queued::ranked).ifPresent(entry -> {
                remove(player, QueueLeaveEvent.Reason.LEFT);
                messages.send(player, Message.RANKED_SEASON_CHANGED);
            });
        }
    }

    // ─── Queries ──────────────────────────────────────────────────────────────

    /** The queue a player is in. */
    public Optional<Queued> queued(UUID player) {
        Optional<UnrankedQueue.Entry> entry = unranked.entry(player);
        if (entry.isPresent()) {
            return Optional.of(new Queued(entry.get().kit(), Type.UNRANKED, entry.get().joinedAt()));
        }
        Optional<TeamQueue.Group> group = duos.groupOf(player);
        if (group.isPresent()) {
            return Optional.of(new Queued(group.get().kit(), Type.DUO, group.get().joinedAt()));
        }
        return ranked.entry(player).map(rankedEntry -> new Queued(rankedEntry.kit(), Type.RANKED, rankedEntry.joinedAt()));
    }

    /** Players in all queues. */
    public int totalQueued() {
        int total = 0;
        for (LoadedKit kit : kits.kits()) {
            total += queued(kit.id(), false) + queued(kit.id(), true);
        }
        return total + duos.waiting();
    }

    /** The rating range a ranked player accepts right now (0 if not in the ranked queue). */
    public int range(UUID player) {
        return ranked.entry(player).map(entry -> ranked.range(entry, System.currentTimeMillis())).orElse(0);
    }

    public int queued(String kitId, boolean rankedQueue) {
        return rankedQueue ? ranked.size(kitId) : unranked.size(kitId);
    }

    public int queued(String kitId, Type type) {
        return type == Type.DUO ? duos.waiting(kitId) : queued(kitId, type == Type.RANKED);
    }

    public int fighting(String kitId, boolean rankedQueue) {
        return matches.playersInMatches(kitId, MatchMode.SOLO, rankedQueue);
    }

    public int fighting(String kitId, Type type) {
        return type == Type.DUO ? matches.playersInMatches(kitId, MatchMode.DUO, false)
                : fighting(kitId, type == Type.RANKED);
    }

    /** Waiting and fighting players of a queue, updated every second; safe to call from any thread. */
    public Counts counts(String kitId, boolean rankedQueue) {
        return counts.getOrDefault((rankedQueue ? "ranked:" : "unranked:") + kitId, new Counts(0, 0));
    }

    private void tick() {
        Map<String, Counts> snapshot = new HashMap<>();
        for (LoadedKit kit : kits.kits()) {
            snapshot.put("unranked:" + kit.id(), new Counts(queued(kit.id(), false), fighting(kit.id(), false)));
            snapshot.put("ranked:" + kit.id(), new Counts(queued(kit.id(), true), fighting(kit.id(), true)));
        }
        counts = Map.copyOf(snapshot);
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            queued(player.getUniqueId()).ifPresent(entry -> {
                long seconds = (now - entry.joinedAt()) / 1000;
                String kitName = kits.kit(entry.kit()).map(kit -> kit.kit().displayName()).orElse(entry.kit());
                String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                if (entry.type() == Type.DUO) {
                    messages.send(player, Message.QUEUE_DUO_SEARCHING, formatted("kit", kitName),
                            placeholder("time", time));
                } else if (entry.ranked()) {
                    int range = ranked.entry(player.getUniqueId()).map(rankedEntry -> ranked.range(rankedEntry, now)).orElse(0);
                    messages.send(player, Message.QUEUE_RANKED_SEARCHING, formatted("kit", kitName),
                            placeholder("time", time), placeholder("range", range));
                } else {
                    messages.send(player, Message.QUEUE_SEARCHING, formatted("kit", kitName), placeholder("time", time));
                }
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
