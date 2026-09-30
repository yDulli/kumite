package gg.kumite.paper.web;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import gg.kumite.core.clan.Clan;
import gg.kumite.core.clan.ClanMember;
import gg.kumite.core.clan.ClanRecord;
import gg.kumite.core.match.CombatStats;
import gg.kumite.core.rating.Belt;
import gg.kumite.core.rating.BeltLadder;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.stats.KitStats;
import gg.kumite.core.web.WebInput;
import gg.kumite.paper.clan.ClanService;
import gg.kumite.paper.config.RankedSettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.ranked.LeaderboardService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.storage.ClanRepository;
import gg.kumite.paper.storage.ClanWarRecord;
import gg.kumite.paper.storage.EventRepository;
import gg.kumite.paper.storage.MatchRepository;
import gg.kumite.paper.storage.PlayerRepository;
import gg.kumite.paper.storage.RatingRepository;
import gg.kumite.paper.storage.Season;
import gg.kumite.paper.storage.StatsRepository;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;

/**
 * The web pages' data from Kumite's storage and services. Thread-safe: the kits are copied on the main thread
 * ({@link #refresh()}), everything else comes from the database, from concurrent caches or from settings.
 */
public final class PaperWebData implements WebData {

    private static final int HISTORY = 20;
    /** Duels counted for a head to head; the page lists the latest of them. */
    private static final int VERSUS_COUNTED = 500;
    private static final int VERSUS_LISTED = 20;
    private static final int CLAN_WARS = 20;
    private static final int EVENTS = 20;
    private static final Gson GSON = new Gson();
    private static final Pattern FIRST_COLOR = Pattern.compile("<(?:color:|c:)?(#[0-9A-Fa-f]{6})>");

    private final KitService kits;
    private final SeasonService seasons;
    private final LeaderboardService leaderboards;
    private final PlayerRepository players;
    private final RatingRepository ratings;
    private final StatsRepository stats;
    private final MatchRepository matches;
    private final Supplier<RankedSettings> ranked;
    private final Supplier<String> name;
    private final Supplier<String> language;
    private final Supplier<WebModel.Live> live;
    // Clans are immutable snapshots in concurrent maps: safe to read from the web threads.
    private final ClanService clans;
    private final ClanRepository clanRepository;
    // The running event is a snapshot the event service replaces on the main thread.
    private final Supplier<WebModel.EventDetail> liveEvent;
    private final EventRepository events;
    private volatile List<WebModel.KitInfo> kitInfo = List.of();

    public PaperWebData(KitService kits, SeasonService seasons, LeaderboardService leaderboards, PlayerRepository players,
                        RatingRepository ratings, StatsRepository stats, MatchRepository matches,
                        Supplier<RankedSettings> ranked, Supplier<String> name, Supplier<String> language,
                        Supplier<WebModel.Live> live, ClanService clans, ClanRepository clanRepository,
                        Supplier<WebModel.EventDetail> liveEvent, EventRepository events) {
        this.live = live;
        this.liveEvent = liveEvent;
        this.events = events;
        this.clans = clans;
        this.clanRepository = clanRepository;
        this.kits = kits;
        this.seasons = seasons;
        this.leaderboards = leaderboards;
        this.players = players;
        this.ratings = ratings;
        this.stats = stats;
        this.matches = matches;
        this.ranked = ranked;
        this.name = name;
        this.language = language;
    }

    /** Copies the kits for the web threads. Main thread; call after (re)loading kits. */
    public void refresh() {
        List<WebModel.KitInfo> list = new ArrayList<>();
        for (LoadedKit kit : kits.kits()) {
            String displayName = kit.kit().displayName();
            Matcher color = FIRST_COLOR.matcher(displayName);
            list.add(new WebModel.KitInfo(kit.id(), MiniMessage.miniMessage().stripTags(displayName),
                    color.find() ? color.group(1).toUpperCase(Locale.ROOT) : null, kit.kit().ranked()));
        }
        kitInfo = List.copyOf(list);
    }

    @Override
    public WebModel.ServerInfo server() {
        RankedSettings settings = ranked.get();
        List<WebModel.SeasonInfo> seasonList = seasons.all().stream().map(PaperWebData::season).toList();
        Integer current = seasons.active().map(Season::id).orElse(null);
        List<WebModel.BeltInfo> belts = settings.belts().belts().stream().map(PaperWebData::belt).toList();
        List<WebModel.KitInfo> kits = kitInfo.stream().map(kit -> !kit.ranked() || current == null ? kit
                : new WebModel.KitInfo(kit.id(), kit.name(), kit.color(), true,
                        leaderboards.board(current, kit.id()).map(LeaderboardService.Board::placed).orElse(0))).toList();
        return new WebModel.ServerInfo(name.get(), language.get(), kits, seasonList, current, belts,
                settings.rules().placements());
    }

    @Override
    public CompletableFuture<Optional<WebModel.PlayerProfile>> player(String query) {
        Optional<UUID> uuid = WebInput.uuid(query);
        CompletableFuture<Optional<PlayerRepository.KnownPlayer>> known = uuid.isPresent()
                ? players.find(uuid.get()) : players.find(query);
        return known.thenCompose(found -> found.isEmpty()
                ? CompletableFuture.completedFuture(Optional.empty())
                : profile(found.get()).thenApply(Optional::of));
    }

    private CompletableFuture<WebModel.PlayerProfile> profile(PlayerRepository.KnownPlayer player) {
        Optional<Season> season = seasons.active();
        CompletableFuture<Map<String, KitStats>> kitStats = stats.load(player.uuid());
        CompletableFuture<Map<String, PlayerRating>> kitRatings = season.isPresent()
                ? ratings.load(player.uuid(), season.get().id()) : CompletableFuture.completedFuture(Map.of());
        CompletableFuture<List<MatchRepository.HistoryEntry>> history = matches.history(player.uuid(), HISTORY);
        CompletableFuture<List<MatchRepository.RatingPoint>> chart = season.isPresent()
                ? matches.ratingHistory(player.uuid(), season.get().id()) : CompletableFuture.completedFuture(List.of());
        return kitStats.thenCombine(kitRatings, (statsByKit, ratingsByKit) -> {
            List<WebModel.KitStanding> standings = new ArrayList<>();
            KitStats total = KitStats.EMPTY;
            for (WebModel.KitInfo kit : kitInfo) {
                KitStats kitRecord = statsByKit.getOrDefault(kit.id(), KitStats.EMPTY);
                total = total.plus(kitRecord);
                PlayerRating rating = ratingsByKit.get(kit.id());
                WebModel.Rating view = kit.ranked() && rating != null && season.isPresent()
                        ? rating(player.uuid(), season.get().id(), kit.id(), rating) : null;
                if (kitRecord.matches() > 0 || view != null) {
                    standings.add(new WebModel.KitStanding(kit.id(), record(kitRecord), view));
                }
            }
            return new Parts(standings, record(total));
        }).thenCombine(history, (parts, entries) -> new WebModel.PlayerProfile(player.uuid().toString(), player.name(),
                season.map(PaperWebData::season).orElse(null), parts.total(), parts.kits(),
                entries.stream().map(PaperWebData::history).toList(), Map.of(), null))
                .thenCombine(chart, (profile, points) -> {
                    Map<String, List<WebModel.RatingPoint>> byKit = new LinkedHashMap<>();
                    for (MatchRepository.RatingPoint point : points) {
                        byKit.computeIfAbsent(point.kit(), kit -> new ArrayList<>())
                                .add(new WebModel.RatingPoint(point.at(), point.rating()));
                    }
                    return new WebModel.PlayerProfile(profile.uuid(), profile.name(), profile.season(), profile.total(),
                            profile.kits(), profile.history(), Map.copyOf(byKit),
                            clans.enabled() ? clans.clan(player.uuid()).map(clan -> new WebModel.ClanRef(clan.tag(),
                                    clan.name(), hex(clan))).orElse(null) : null);
                });
    }

    @Override
    public WebModel.Clans clans() {
        if (!clans.enabled()) {
            return new WebModel.Clans(List.of());
        }
        List<Clan> ranking = clans.ranking();
        List<WebModel.ClanSummary> list = new ArrayList<>();
        for (int i = 0; i < ranking.size(); i++) {
            list.add(summary(ranking.get(i), i + 1));
        }
        return new WebModel.Clans(list);
    }

    @Override
    public CompletableFuture<Optional<WebModel.ClanDetail>> clan(String tag) {
        Clan clan = clans.enabled() ? clans.byTag(tag).orElse(null) : null;
        if (clan == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        List<WebModel.ClanMember> members = clan.memberList().stream().map(member -> new WebModel.ClanMember(
                member.player().toString(), member.name(), member.role().id(), member.joinedAt())).toList();
        return clanRepository.wars(clan.id(), CLAN_WARS).thenApply(wars -> Optional.of(new WebModel.ClanDetail(
                summary(clan, clans.rank(clan)), members, wars.stream().map(war -> war(clan.id(), war)).toList())));
    }

    @Override
    public CompletableFuture<WebModel.Events> events() {
        WebModel.EventDetail running = liveEvent.get();
        return events.recent(EVENTS).thenApply(stored -> new WebModel.Events(running == null ? null : running.event(),
                stored.stream().map(PaperWebData::summary).toList()));
    }

    @Override
    public CompletableFuture<Optional<WebModel.EventDetail>> event(String id) {
        WebModel.EventDetail running = liveEvent.get();
        if (running != null && running.event().id().equals(id)) {
            return CompletableFuture.completedFuture(Optional.of(running));
        }
        return events.find(id).thenApply(stored -> stored.map(event -> {
            try {
                WebModel.EventDetail detail = GSON.fromJson(event.data(), WebModel.EventDetail.class);
                if (detail != null && detail.event() != null) {
                    return detail;
                }
            } catch (JsonParseException ignored) {
                // Only the summary then.
            }
            return new WebModel.EventDetail(summary(event), List.of(), List.of(), List.of(), List.of(), null);
        }));
    }

    private static WebModel.EventSummary summary(EventRepository.StoredEvent event) {
        WebModel.PlayerRef winner = event.winner() == null ? null
                : new WebModel.PlayerRef(event.winner().toString(), event.winnerName());
        return new WebModel.EventSummary(event.id(), event.type(), event.kit(), event.host(), "finished",
                event.players(), winner == null ? 0 : 1, winner, event.startedAt(), event.endedAt());
    }

    private WebModel.ClanSummary summary(Clan clan, int rank) {
        ClanRecord record = clan.record();
        int strength = clans.strength(clan);
        ClanMember leader = clan.leader();
        return new WebModel.ClanSummary(clan.tag(), clan.name(), hex(clan), record.displayRating(), rank, record.wars(),
                record.wins(), record.losses(), record.draws(), clan.size(), strength == 0 ? null : strength,
                new WebModel.PlayerRef(leader.player().toString(), leader.name()), clan.createdAt());
    }

    private static String hex(Clan clan) {
        return clan.color() == null ? null : clan.color().hex();
    }

    /** A war from the view of the clan with this id. */
    private static WebModel.ClanWar war(long clan, ClanWarRecord war) {
        boolean first = war.firstClan() != null && war.firstClan() == clan;
        String result = switch (war.outcome()) {
            case DRAW -> "draw";
            case FIRST -> first ? "win" : "loss";
            case SECOND -> first ? "loss" : "win";
        };
        double before = first ? war.firstRatingBefore() : war.secondRatingBefore();
        double after = first ? war.firstRatingAfter() : war.secondRatingAfter();
        List<WebModel.ClanDuel> duels = war.duels().stream().map(duel -> {
            String duelResult = switch (duel.result()) {
                case DRAW -> "draw";
                case FIRST -> first ? "win" : "loss";
                case SECOND -> first ? "loss" : "win";
            };
            WebModel.PlayerRef a = new WebModel.PlayerRef(duel.first().toString(), duel.firstName());
            WebModel.PlayerRef b = new WebModel.PlayerRef(duel.second().toString(), duel.secondName());
            return new WebModel.ClanDuel(duel.match(), first ? a : b, first ? b : a, duelResult);
        }).toList();
        return new WebModel.ClanWar(war.id(), first ? new WebModel.ClanRef(war.secondTag(), war.secondName(), null)
                : new WebModel.ClanRef(war.firstTag(), war.firstName(), null), result,
                first ? war.firstPoints() : war.secondPoints(), first ? war.secondPoints() : war.firstPoints(),
                war.kit(), war.endedAt(), (int) Math.round(after) - (int) Math.round(before), duels);
    }

    private record Parts(List<WebModel.KitStanding> kits, WebModel.Record total) {
    }

    private WebModel.Rating rating(UUID player, int season, String kit, PlayerRating rating) {
        BeltLadder ladder = ranked.get().belts();
        Integer position = null;
        Integer dan = null;
        if (rating.isPlaced()) {
            OptionalInt known = leaderboards.position(player, season, kit, rating.rating());
            if (known.isPresent()) {
                position = known.getAsInt();
                OptionalInt grade = ladder.dan(position);
                dan = grade.isPresent() ? grade.getAsInt() : null;
            }
        }
        return new WebModel.Rating(rating.displayRating(), rating.isPlaced(), rating.placementsLeft(), rating.games(),
                rating.wins(), rating.losses(), (int) Math.round(rating.peak()),
                rating.isPlaced() ? belt(ladder.belt(rating.rating())) : null, position, dan);
    }

    @Override
    public CompletableFuture<Optional<WebModel.Versus>> versus(String first, String second) {
        return known(first).thenCombine(known(second), (a, b) -> a.isEmpty() || b.isEmpty()
                || a.get().uuid().equals(b.get().uuid()) ? null : new PlayerRepository.KnownPlayer[] {a.get(), b.get()})
                .thenCompose(pair -> pair == null ? CompletableFuture.completedFuture(Optional.empty())
                        : matches.versus(pair[0].uuid(), pair[1].uuid(), VERSUS_COUNTED).thenApply(duels -> {
                            int wins = (int) duels.stream().filter(duel -> duel.result().equals("win")).count();
                            int losses = (int) duels.stream().filter(duel -> duel.result().equals("loss")).count();
                            int draws = (int) duels.stream().filter(duel -> duel.result().equals("draw")).count();
                            return Optional.of(new WebModel.Versus(ref(pair[0]), ref(pair[1]), wins, losses, draws,
                                    duels.stream().limit(VERSUS_LISTED).map(duel -> new WebModel.VersusMatch(
                                            duel.matchId(), duel.kit(), duel.mode().id(), duel.ranked(), duel.endedAt(),
                                            duel.durationMillis(), duel.result())).toList()));
                        }));
    }

    private CompletableFuture<Optional<PlayerRepository.KnownPlayer>> known(String query) {
        Optional<UUID> uuid = WebInput.uuid(query);
        return uuid.isPresent() ? players.find(uuid.get()) : players.find(query);
    }

    private static WebModel.PlayerRef ref(PlayerRepository.KnownPlayer player) {
        return new WebModel.PlayerRef(player.uuid().toString(), player.name());
    }

    @Override
    public CompletableFuture<Optional<WebModel.Match>> match(String id) {
        return matches.find(id).thenApply(found -> found.map(this::match));
    }

    private WebModel.Match match(MatchRepository.StoredMatch stored) {
        List<List<WebModel.MatchPlayer>> teams = new ArrayList<>();
        int team = Integer.MIN_VALUE;
        for (MatchRepository.StoredPlayer player : stored.players()) {
            if (player.team() != team) {
                teams.add(new ArrayList<>());
                team = player.team();
            }
            boolean winner = stored.winnerTeam() != null && stored.winnerTeam() == player.team();
            teams.getLast().add(new WebModel.MatchPlayer(player.uuid().toString(), player.name(), player.team(), winner,
                    player.ratingBefore(), player.ratingAfter(), combat(player.stats(), player.health())));
        }
        WebModel.SeasonInfo season = stored.season() == null ? null
                : seasons.season(stored.season()).map(PaperWebData::season).orElse(null);
        return new WebModel.Match(stored.id(), stored.kit(), stored.arena(), stored.mode().id(), stored.ranked(), season,
                stored.startedAt(), stored.endedAt(), stored.durationMillis(), stored.endReason(), stored.winnerTeam(),
                teams.stream().map(List::copyOf).toList());
    }

    @Override
    public CompletableFuture<Optional<WebModel.Leaderboard>> leaderboard(String kit, OptionalInt seasonId) {
        Optional<Season> season = seasonId.isPresent() ? seasons.season(seasonId.getAsInt()) : seasons.active();
        boolean known = kitInfo.stream().anyMatch(info -> info.id().equals(kit) && info.ranked());
        if (season.isEmpty() || !known) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        int id = season.get().id();
        Optional<LeaderboardService.Board> cached = leaderboards.board(id, kit);
        CompletableFuture<LeaderboardService.Board> board = cached.isPresent()
                ? CompletableFuture.completedFuture(cached.get()) : leaderboards.load(id, kit);
        BeltLadder ladder = ranked.get().belts();
        return board.thenApply(loaded -> Optional.of(new WebModel.Leaderboard(kit, season(season.get()), loaded.placed(),
                loaded.entries().stream().map(entry -> {
                    OptionalInt dan = ladder.dan(entry.position());
                    return new WebModel.LeaderboardRow(entry.position(), entry.player().toString(), entry.name(),
                            entry.rating().displayRating(), belt(ladder.belt(entry.rating().rating())),
                            dan.isPresent() ? dan.getAsInt() : null, entry.rating().wins(), entry.rating().losses());
                }).toList())));
    }

    @Override
    public WebModel.Live live() {
        return live.get();
    }

    @Override
    public Optional<String> skinUrl(UUID player) {
        // Offline-mode UUIDs (version 3) have no Mojang profile to look up. Only players who played here are looked
        // up at all: random UUIDs from visitors must not make the server flood Mojang.
        if (player.version() != 4 || players.find(player).join().isEmpty()) {
            return Optional.empty();
        }
        PlayerProfile profile = Bukkit.createProfile(player);
        // Web threads may block: this asks Mojang (Paper caches the answer).
        if (!profile.hasTextures() && !profile.complete(true)) {
            return Optional.empty();
        }
        URL skin = profile.getTextures().getSkin();
        return skin == null ? Optional.empty() : Optional.of(skin.toString());
    }

    // ─── Conversions ──────────────────────────────────────────────────────────

    private static WebModel.SeasonInfo season(Season season) {
        return new WebModel.SeasonInfo(season.id(), season.name(), season.active(), season.startsAt(), season.endsAt());
    }

    private static WebModel.BeltInfo belt(Belt belt) {
        return new WebModel.BeltInfo(belt.name(), belt.color().toUpperCase(Locale.ROOT), belt.minRating());
    }

    private static WebModel.Record record(KitStats stats) {
        return new WebModel.Record(stats.matches(), stats.wins(), stats.losses(), stats.draws(), stats.kills(),
                stats.deaths(), stats.winRate(), stats.currentStreak(), stats.bestStreak());
    }

    private static WebModel.HistoryItem history(MatchRepository.HistoryEntry entry) {
        return new WebModel.HistoryItem(entry.matchId(), entry.kit(), entry.mode().id(), entry.ranked(), entry.endedAt(),
                entry.durationMillis(), entry.result(), List.copyOf(entry.opponents()), entry.ratingBefore(),
                entry.ratingAfter());
    }

    /** Stats of one player in a match; health and damage in hearts like in the chat summary. */
    private static WebModel.Combat combat(CombatStats.Summary stats, double health) {
        return new WebModel.Combat(stats.hits(), stats.longestCombo(), hearts(stats.damageDealt()),
                hearts(stats.damageTaken()), stats.criticalHits(), stats.potionsThrown(), stats.potionsMissed(),
                stats.potionAccuracy(), stats.pearlsThrown(), stats.goldenApplesEaten(), stats.arrowsShot(),
                stats.arrowsHit(), stats.bowAccuracy(), health < 0 ? null : hearts(health));
    }

    private static double hearts(double health) {
        return Math.round(health * 5) / 10.0;
    }
}
