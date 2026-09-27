package gg.kumite.paper.clan;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanRecord;
import gg.kumite.core.clan.ClanRole;
import gg.kumite.core.clan.ClanWarRating;
import gg.kumite.core.clan.ClanWarTally;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.match.MatchMode;
import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.core.util.Ulid;
import gg.kumite.paper.config.ClanSettings;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.match.FinishedMatch;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.ClanRepository;
import gg.kumite.paper.storage.ClanWarRecord;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Clan wars: a leader or officer challenges another clan; once accepted, members of both clans sign up; then every
 * pair of fighters plays a normal (unranked) 1v1 at the same time. More won duels win the war; both clan ratings change
 * (Elo) and the war is stored. A clan has at most one challenge or war at a time. Main thread.
 */
public final class ClanWarService {

    private enum State {
        CHALLENGED, GATHERING, FIGHTING
    }

    /** One pair of fighters; {@code result} stays {@code null} while the duel runs. */
    private static final class Duel {
        private final UUID first;
        private final String firstName;
        private final UUID second;
        private final String secondName;
        private String match;
        private ClanWarTally.Duel result;

        Duel(Player first, Player second) {
            this.first = first.getUniqueId();
            this.firstName = first.getName();
            this.second = second.getUniqueId();
            this.secondName = second.getName();
        }
    }

    private static final class War {
        private final String id;
        private final long first;
        private final long second;
        private final LoadedKit kit;
        private final int size;
        private final Set<UUID> firstFighters = new LinkedHashSet<>();
        private final Set<UUID> secondFighters = new LinkedHashSet<>();
        private final List<Duel> duels = new ArrayList<>();
        private State state = State.CHALLENGED;
        private long deadline;
        private long startedAt;
        /** Wars between the same clans within the repeat window before this one. */
        private int repeats;

        War(String id, long first, long second, LoadedKit kit, int size, long deadline) {
            this.id = id;
            this.first = first;
            this.second = second;
            this.kit = kit;
            this.size = size;
            this.deadline = deadline;
        }

        boolean isFirst(long clan) {
            return clan == first;
        }

        Set<UUID> fighters(long clan) {
            return isFirst(clan) ? firstFighters : secondFighters;
        }
    }

    private final ClanService clans;
    private final ClanRepository repository;
    private final MatchService matches;
    private final PlayerStateService states;
    private final PartyService parties;
    private final MessageService messages;
    private final PaperScheduler scheduler;
    private final Supplier<ClanSettings> settings;
    private final KumiteLogger log;
    private final Map<Long, War> byClan = new HashMap<>();
    private final Map<String, War> byMatch = new HashMap<>();
    private TaskHandle ticker;

    public ClanWarService(ClanService clans, ClanRepository repository, MatchService matches, PlayerStateService states,
                          PartyService parties, MessageService messages, PaperScheduler scheduler,
                          Supplier<ClanSettings> settings, KumiteLogger log) {
        this.clans = clans;
        this.repository = repository;
        this.matches = matches;
        this.states = states;
        this.parties = parties;
        this.messages = messages;
        this.scheduler = scheduler;
        this.settings = settings;
        this.log = log;
    }

    public void start() {
        ticker = scheduler.runSyncTimer(this::tick, 20, 20);
        matches.onEnd(this::duelEnded);
        // A duel whose arena never became ready ends without a result: it counts for nobody.
        matches.onCleanup(match -> duelDone(match.id(), ClanWarTally.Duel.DRAW));
        clans.onDisband(clan -> {
            War war = byClan.get(clan.id());
            if (war != null && war.state != State.FIGHTING) {
                remove(war);
            }
        });
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
    }

    /** Whether the clan has an open challenge or a running war. */
    public boolean busy(Clan clan) {
        return byClan.containsKey(clan.id());
    }

    // ─── Challenge ────────────────────────────────────────────────────────────

    public void challenge(Player actor, String tag, LoadedKit kit, Integer requestedSize) {
        Clan own = clans.requireRole(actor, ClanRole::canManageWars, Message.CLAN_NOT_OFFICER);
        if (own == null) {
            return;
        }
        Optional<Clan> other = clans.byTag(tag);
        if (other.isEmpty()) {
            messages.send(actor, Message.CLAN_UNKNOWN, placeholder("tag", tag));
            return;
        }
        if (other.get().id() == own.id()) {
            messages.send(actor, Message.CLAN_WAR_SELF);
            return;
        }
        int size = requestedSize == null ? settings.get().defaultSize() : requestedSize;
        if (size < 1 || size > settings.get().maxSize()) {
            messages.send(actor, Message.CLAN_WAR_SIZE, placeholder("max", settings.get().maxSize()));
            return;
        }
        if (busy(own)) {
            messages.send(actor, Message.CLAN_WAR_BUSY);
            return;
        }
        if (busy(other.get())) {
            messages.send(actor, Message.CLAN_WAR_OTHER_BUSY, placeholder("tag", other.get().tag()));
            return;
        }
        long now = System.currentTimeMillis();
        War war = new War(Ulid.next(now, ThreadLocalRandom.current()), own.id(), other.get().id(), kit, size,
                now + settings.get().challengeTimeout().toMillis());
        byClan.put(own.id(), war);
        byClan.put(other.get().id(), war);
        long seconds = settings.get().challengeTimeout().toSeconds();
        TagResolver kitName = formatted("kit", kit.kit().displayName());
        clans.broadcast(own, null, Message.CLAN_WAR_CHALLENGE_SENT, placeholder("tag", other.get().tag()), kitName,
                placeholder("size", size), placeholder("seconds", seconds));
        clans.broadcast(other.get(), null, Message.CLAN_WAR_CHALLENGE_RECEIVED, placeholder("tag", own.tag()),
                placeholder("name", own.name()), placeholder("player", actor.getName()), kitName,
                placeholder("size", size), placeholder("seconds", seconds),
                runCommand("accept", "/clan war accept " + own.tag()), runCommand("deny", "/clan war deny " + own.tag()));
        log.info("[" + own.tag() + "] challenges [" + other.get().tag() + "] to a clan war (" + kit.id() + ", " + size
                + " duels)");
    }

    /** The challenged clan answers ({@code tag} = the challenging clan). */
    public void answer(Player actor, String tag, boolean accept) {
        Clan own = clans.requireRole(actor, ClanRole::canManageWars, Message.CLAN_NOT_OFFICER);
        if (own == null) {
            return;
        }
        War war = byClan.get(own.id());
        Clan challenger = war == null ? null : clans.clan(war.first).orElse(null);
        if (war == null || war.state != State.CHALLENGED || war.isFirst(own.id()) || challenger == null
                || !challenger.tagKey().equals(tag.toLowerCase(Locale.ROOT))) {
            messages.send(actor, Message.CLAN_WAR_NO_CHALLENGE, placeholder("tag", tag));
            return;
        }
        if (!accept) {
            remove(war);
            messages.send(actor, Message.CLAN_WAR_YOU_DENIED, placeholder("tag", challenger.tag()));
            clans.broadcast(challenger, null, Message.CLAN_WAR_DENIED, placeholder("tag", own.tag()));
            return;
        }
        war.state = State.GATHERING;
        war.deadline = System.currentTimeMillis() + settings.get().gatherTime().toMillis();
        TagResolver[] gather = {placeholder("first", challenger.tag()), placeholder("second", own.tag()),
                formatted("kit", war.kit.kit().displayName()), placeholder("size", war.size),
                placeholder("seconds", settings.get().gatherTime().toSeconds()), runCommand("join", "/clan war join")};
        clans.broadcast(challenger, null, Message.CLAN_WAR_GATHER, gather);
        clans.broadcast(own, null, Message.CLAN_WAR_GATHER, gather);
        long window = settings.get().repeatWindow().toMillis();
        if (window > 0) {
            repository.countWars(war.first, war.second, System.currentTimeMillis() - window).thenAcceptAsync(count -> {
                war.repeats = count;
                if (count > 0) {
                    int percent = (int) Math.round(100.0 / (1 + count));
                    clans.broadcast(challenger, null, Message.CLAN_WAR_REPEAT, placeholder("tag", own.tag()),
                            placeholder("count", count), placeholder("percent", percent));
                    clans.broadcast(own, null, Message.CLAN_WAR_REPEAT, placeholder("tag", challenger.tag()),
                            placeholder("count", count), placeholder("percent", percent));
                }
            }, scheduler.syncExecutor()).exceptionally(error -> {
                log.warn("Could not count the earlier clan wars: " + error);
                return null;
            });
        }
    }

    /** A member signs up to fight for their clan. */
    public void join(Player player) {
        Clan own = clans.requireClan(player);
        if (own == null) {
            return;
        }
        War war = byClan.get(own.id());
        if (war == null || war.state != State.GATHERING) {
            messages.send(player, Message.CLAN_WAR_NO_WAR);
            return;
        }
        Set<UUID> fighters = war.fighters(own.id());
        if (fighters.contains(player.getUniqueId())) {
            messages.send(player, Message.CLAN_WAR_ALREADY);
            return;
        }
        if (fighters.size() >= war.size) {
            messages.send(player, Message.CLAN_WAR_FULL, placeholder("size", war.size));
            return;
        }
        if (!canFight(player, true)) {
            return;
        }
        fighters.add(player.getUniqueId());
        TagResolver[] signedUp = {placeholder("player", player.getName()), placeholder("tag", own.tag()),
                placeholder("count", fighters.size()), placeholder("size", war.size)};
        clans.clan(war.first).ifPresent(clan -> clans.broadcast(clan, null, Message.CLAN_WAR_SIGNED_UP, signedUp));
        clans.clan(war.second).ifPresent(clan -> clans.broadcast(clan, null, Message.CLAN_WAR_SIGNED_UP, signedUp));
        if (war.firstFighters.size() == war.size && war.secondFighters.size() == war.size) {
            begin(war);
        }
    }

    private boolean canFight(Player player, boolean tell) {
        if (parties.isInParty(player.getUniqueId())) {
            if (tell) {
                messages.send(player, Message.CLAN_WAR_PARTY);
            }
            return false;
        }
        if (states.isBusy(player)) {
            if (tell) {
                messages.send(player, Message.CLAN_WAR_BUSY_PLAYER);
            }
            return false;
        }
        return true;
    }

    // ─── Fighting ─────────────────────────────────────────────────────────────

    private void tick() {
        long now = System.currentTimeMillis();
        for (War war : List.copyOf(new LinkedHashSet<>(byClan.values()))) {
            if (war.state == State.FIGHTING || war.deadline > now) {
                continue;
            }
            if (war.state == State.CHALLENGED) {
                remove(war);
                Clan first = clans.clan(war.first).orElse(null);
                Clan second = clans.clan(war.second).orElse(null);
                if (first != null && second != null) {
                    clans.broadcast(first, null, Message.CLAN_WAR_EXPIRED, placeholder("tag", second.tag()));
                    clans.broadcast(second, null, Message.CLAN_WAR_EXPIRED, placeholder("tag", first.tag()));
                }
            } else {
                begin(war);
            }
        }
    }

    /** Pairs the signed-up fighters who can still fight and starts every duel. */
    private void begin(War war) {
        Clan first = clans.clan(war.first).orElse(null);
        Clan second = clans.clan(war.second).orElse(null);
        List<Player> firstReady = ready(war.firstFighters, first);
        List<Player> secondReady = ready(war.secondFighters, second);
        int pairs = Math.min(firstReady.size(), secondReady.size());
        if (first == null || second == null || pairs == 0) {
            remove(war);
            if (first != null) {
                clans.broadcast(first, null, Message.CLAN_WAR_CANCELLED);
            }
            if (second != null) {
                clans.broadcast(second, null, Message.CLAN_WAR_CANCELLED);
            }
            return;
        }
        war.state = State.FIGHTING;
        war.startedAt = System.currentTimeMillis();
        TagResolver[] start = {placeholder("first", first.tag()), placeholder("second", second.tag()),
                placeholder("duels", pairs)};
        clans.broadcast(first, null, Message.CLAN_WAR_START, start);
        clans.broadcast(second, null, Message.CLAN_WAR_START, start);
        for (int i = 0; i < pairs; i++) {
            Player a = firstReady.get(i);
            Player b = secondReady.get(i);
            Duel duel = new Duel(a, b);
            war.duels.add(duel);
            MatchService.StartResult result = matches.start(List.of(List.of(a), List.of(b)), war.kit,
                    Match.Origin.CLAN_WAR, MatchMode.SOLO, false);
            Match match = result == MatchService.StartResult.STARTED ? matches.match(a.getUniqueId()) : null;
            if (match == null) {
                duel.result = ClanWarTally.Duel.DRAW;
                messages.send(a, Message.CLAN_WAR_DUEL_FAILED, placeholder("player", b.getName()));
                messages.send(b, Message.CLAN_WAR_DUEL_FAILED, placeholder("player", a.getName()));
            } else {
                duel.match = match.id();
                byMatch.put(match.id(), war);
            }
        }
        log.info("Clan war [" + first.tag() + "] vs [" + second.tag() + "] started: " + pairs + " duel(s)");
        finishIfDone(war);
    }

    private List<Player> ready(Set<UUID> fighters, Clan clan) {
        List<Player> ready = new ArrayList<>();
        for (UUID id : fighters) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && clan != null && clan.isMember(id) && canFight(player, false)) {
                ready.add(player);
            }
        }
        return ready;
    }

    private void duelEnded(Match match, FinishedMatch finished) {
        War war = byMatch.get(match.id());
        if (war == null) {
            return;
        }
        ClanWarTally.Duel result = finished.winner() < 0 ? ClanWarTally.Duel.DRAW
                : finished.winner() == 0 ? ClanWarTally.Duel.FIRST : ClanWarTally.Duel.SECOND;
        duelDone(match.id(), result);
    }

    private void duelDone(String matchId, ClanWarTally.Duel result) {
        War war = byMatch.remove(matchId);
        if (war == null) {
            return;
        }
        for (Duel duel : war.duels) {
            if (matchId.equals(duel.match) && duel.result == null) {
                duel.result = result;
            }
        }
        finishIfDone(war);
    }

    private void finishIfDone(War war) {
        if (war.state != State.FIGHTING || war.duels.stream().anyMatch(duel -> duel.result == null)) {
            return;
        }
        remove(war);
        Clan first = clans.clan(war.first).orElse(null);
        Clan second = clans.clan(war.second).orElse(null);
        ClanWarTally.Result tally = ClanWarTally.count(war.duels.stream().map(duel -> duel.result).toList());
        ClanRecord firstBefore = first != null ? first.record() : ClanRecord.NEW;
        ClanRecord secondBefore = second != null ? second.record() : ClanRecord.NEW;
        // The same two clans again within the repeat window: the war counts less (1/2, 1/3, …).
        double[] ratings = ClanWarRating.update(firstBefore.rating(), secondBefore.rating(), tally.scoreOfFirst(),
                settings.get().kFactor() / (1 + war.repeats));
        ClanRecord firstAfter = firstBefore.after(ratings[0], tally.outcome(), true);
        ClanRecord secondAfter = secondBefore.after(ratings[1], tally.outcome(), false);
        clans.applyRecords(war.first, firstAfter, war.second, secondAfter);

        String firstTag = first != null ? first.tag() : "?";
        String secondTag = second != null ? second.tag() : "?";
        ClanWarRecord record = new ClanWarRecord(war.id, first != null ? war.first : null, firstTag,
                first != null ? first.name() : "?", second != null ? war.second : null, secondTag,
                second != null ? second.name() : "?", war.kit.id(), tally.first(), tally.second(), tally.outcome(),
                firstBefore.rating(), firstAfter.rating(), secondBefore.rating(), secondAfter.rating(), war.startedAt,
                System.currentTimeMillis(), war.duels.stream().map(duel -> new ClanWarRecord.Duel(duel.match, duel.first,
                duel.firstName, duel.second, duel.secondName, duel.result)).toList());
        repository.saveWar(record, firstAfter, secondAfter).whenComplete((ignored, error) -> {
            if (error != null) {
                log.error("Could not store the clan war " + war.id, error);
            }
        });

        if (first != null) {
            tell(first, tally.outcome() == ClanWarTally.Outcome.FIRST, tally.outcome() == ClanWarTally.Outcome.DRAW,
                    firstTag, secondTag, tally.first(), tally.second(), firstBefore, firstAfter);
        }
        if (second != null) {
            tell(second, tally.outcome() == ClanWarTally.Outcome.SECOND, tally.outcome() == ClanWarTally.Outcome.DRAW,
                    secondTag, firstTag, tally.second(), tally.first(), secondBefore, secondAfter);
        }
        if (settings.get().announce()) {
            TagResolver[] placeholders = tally.outcome() == ClanWarTally.Outcome.DRAW
                    ? new TagResolver[] {placeholder("first", firstTag), placeholder("second", secondTag),
                            placeholder("points", tally.first())}
                    : tally.outcome() == ClanWarTally.Outcome.FIRST
                    ? new TagResolver[] {placeholder("winner", firstTag), placeholder("loser", secondTag),
                            placeholder("winnerpoints", tally.first()), placeholder("loserpoints", tally.second())}
                    : new TagResolver[] {placeholder("winner", secondTag), placeholder("loser", firstTag),
                            placeholder("winnerpoints", tally.second()), placeholder("loserpoints", tally.first())};
            Message message = tally.outcome() == ClanWarTally.Outcome.DRAW ? Message.CLAN_WAR_ANNOUNCE_DRAW
                    : Message.CLAN_WAR_ANNOUNCE;
            for (Player player : Bukkit.getOnlinePlayers()) {
                messages.send(player, message, placeholders);
            }
        }
        log.info("Clan war [" + firstTag + "] vs [" + secondTag + "] ended " + tally.first() + "–" + tally.second());
    }

    private void tell(Clan clan, boolean won, boolean draw, String own, String other, int ownPoints, int otherPoints,
                      ClanRecord before, ClanRecord after) {
        int change = after.displayRating() - before.displayRating();
        clans.broadcast(clan, null, draw ? Message.CLAN_WAR_DRAW : won ? Message.CLAN_WAR_WON : Message.CLAN_WAR_LOST,
                placeholder("first", own), placeholder("second", other), placeholder("firstpoints", ownPoints),
                placeholder("secondpoints", otherPoints), placeholder("rating", after.displayRating()),
                placeholder("change", (change >= 0 ? "+" : "") + change));
    }

    private void remove(War war) {
        byClan.remove(war.first, war);
        byClan.remove(war.second, war);
    }
}
