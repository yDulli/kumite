package gg.kumite.paper.display;

import gg.kumite.core.scheduler.TaskHandle;
import gg.kumite.paper.clan.ClanService;
import gg.kumite.paper.config.DisplaySettings;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.match.Match;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.match.MatchSummary;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.SettingsService;
import gg.kumite.paper.queue.QueueService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.Season;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.RenderType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/**
 * The sidebar per player state (lobby, queue, match, spectator), the tab list header and footer, and the health of
 * the other players below their name during matches.
 *
 * <p>Every player gets an own scoreboard. Lines are fixed score entries whose display name changes, and only lines
 * whose text changed are sent – no flickering. The texts live in the message files; a line that uses a placeholder
 * without a value right now (e.g. {@code <potions>} in a kit without potions) is left out.
 *
 * <p>Every sidebar is refreshed once per second, but spread over the 20 ticks of that second (a twentieth of the
 * players per tick), and a rendered line is reused for everyone whose line has the same values in that second – with
 * hundreds of players, rendering all sidebars in one tick made that tick slow (M8 load test).
 */
public final class ScoreboardService {

    private static final int MAX_LINES = 15;
    /** Teams of the clan name tags start with this (see {@link ClanService#nameTag}). */
    private static final String NAME_TAG_TEAM = "kc_";
    /** Ticks one refresh round is spread over. */
    private static final int SLICES = 20;
    private static final Pattern TAG = Pattern.compile("<([a-z0-9_]+)>");

    /** One player's scoreboard and what it currently shows. */
    private static final class Board {
        private final Scoreboard scoreboard;
        private final Objective sidebar;
        private final List<Component> lines = new ArrayList<>();
        private Component title;
        private Objective health;
        private final Map<String, Integer> healthShown = new HashMap<>();

        Board(Scoreboard scoreboard, Objective sidebar) {
            this.scoreboard = scoreboard;
            this.sidebar = sidebar;
        }
    }

    private final SettingsService settings;
    private final MatchService matches;
    private final QueueService queues;
    private final SeasonService seasons;
    private final KitService kits;
    private final PartyService parties;
    private final MessageService messages;
    private final Supplier<DisplaySettings> display;
    private final PaperScheduler scheduler;
    private final Function<UUID, String> clanTag;
    private final Function<UUID, ClanService.NameTag> nameTags;
    private boolean nameTagsPending;
    private final Map<UUID, Board> boards = new HashMap<>();
    private TaskHandle ticker;
    private TaskHandle healthTicker;
    private int ticks;
    private Map<String, String> global = Map.of();
    /** Rendered lines of the current round, by template and the values the template uses. */
    private final Map<String, Component> rendered = new HashMap<>();

    public ScoreboardService(SettingsService settings, MatchService matches, QueueService queues, SeasonService seasons,
                             KitService kits, PartyService parties, MessageService messages,
                             Supplier<DisplaySettings> display, PaperScheduler scheduler,
                             Function<UUID, String> clanTag, Function<UUID, ClanService.NameTag> nameTags) {
        this.clanTag = clanTag;
        this.nameTags = nameTags;
        this.settings = settings;
        this.parties = parties;
        this.matches = matches;
        this.queues = queues;
        this.seasons = seasons;
        this.kits = kits;
        this.messages = messages;
        this.display = display;
        this.scheduler = scheduler;
    }

    public void start() {
        // Once per second the sidebar of everyone, the tab list every other second – a slice of the players per tick.
        ticker = scheduler.runSyncTimer(() -> {
            int slice = ticks % SLICES;
            if (slice == 0) {
                global = globalValues();
                rendered.clear();
            }
            boolean tablist = (ticks / SLICES) % 2 == 0 && display.get().tablist();
            ticks++;
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (Math.floorMod(player.getUniqueId().hashCode(), SLICES) == slice) {
                    update(player, global);
                    if (tablist) {
                        tablist(player, global);
                    }
                }
            }
        }, 20, 1);
        healthTicker = scheduler.runSyncTimer(this::updateHealthScores, 2, 2);
        Bukkit.getOnlinePlayers().forEach(this::join);
    }

    public void shutdown() {
        if (ticker != null) {
            ticker.cancel();
        }
        if (healthTicker != null) {
            healthTicker.cancel();
        }
        for (UUID id : List.copyOf(boards.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
            }
        }
        boards.clear();
    }

    public void join(Player player) {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective sidebar = scoreboard.registerNewObjective("kumite", Criteria.DUMMY, Component.empty());
        sidebar.numberFormat(NumberFormat.blank());
        boards.put(player.getUniqueId(), new Board(scoreboard, sidebar));
        player.setScoreboard(scoreboard);
        update(player, globalValues());
        refreshNameTags();
    }

    public void quit(Player player) {
        boards.remove(player.getUniqueId());
        refreshNameTags();
    }

    /**
     * Brings the clan tags above the heads up to date in every scoreboard – on the next tick, once for everything
     * that changed in this one (joins, quits, clan changes).
     */
    public void refreshNameTags() {
        if (nameTagsPending) {
            return;
        }
        nameTagsPending = true;
        scheduler.runSync(() -> {
            nameTagsPending = false;
            applyNameTags();
        });
    }

    /** One team per clan in every board (a player's own board too), with the tag as prefix and the members as entries. */
    private void applyNameTags() {
        Map<String, Component> prefixes = new HashMap<>();
        Map<String, java.util.Set<String>> entries = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            ClanService.NameTag tag = nameTags.apply(player.getUniqueId());
            if (tag != null) {
                prefixes.put(tag.team(), tag.prefix());
                entries.computeIfAbsent(tag.team(), team -> new java.util.HashSet<>()).add(player.getName());
            }
        }
        for (Board board : boards.values()) {
            for (Team team : List.copyOf(board.scoreboard.getTeams())) {
                if (team.getName().startsWith(NAME_TAG_TEAM) && !prefixes.containsKey(team.getName())) {
                    team.unregister();
                }
            }
            for (Map.Entry<String, Component> wanted : prefixes.entrySet()) {
                Team team = board.scoreboard.getTeam(wanted.getKey());
                if (team == null) {
                    team = board.scoreboard.registerNewTeam(wanted.getKey());
                }
                if (!wanted.getValue().equals(team.prefix())) {
                    team.prefix(wanted.getValue());
                }
                java.util.Set<String> members = entries.get(wanted.getKey());
                for (String entry : List.copyOf(team.getEntries())) {
                    if (!members.contains(entry)) {
                        team.removeEntry(entry);
                    }
                }
                for (String member : members) {
                    if (!team.hasEntry(member)) {
                        team.addEntry(member);
                    }
                }
            }
        }
    }

    /** Shows the new state right away (e.g. after joining a queue). */
    public void refresh(Player player) {
        update(player, globalValues());
    }

    private Map<String, String> globalValues() {
        Map<String, String> values = new HashMap<>();
        values.put("online", String.valueOf(Bukkit.getOnlinePlayers().size()));
        int fighting = 0;
        for (Match match : matches.matches()) {
            for (Match.Participant participant : match.participants()) {
                if (!participant.hasLeft()) {
                    fighting++;
                }
            }
        }
        values.put("fighting", String.valueOf(fighting));
        values.put("queued", String.valueOf(queues.totalQueued()));
        values.put("season", seasons.active().map(Season::name).orElse("-"));
        return values;
    }

    private void update(Player player, Map<String, String> global) {
        Board board = boards.get(player.getUniqueId());
        if (board == null) {
            return;
        }
        Match match = matches.match(player.getUniqueId());
        Match watched = matches.spectating(player.getUniqueId());
        updateHealth(board, match != null ? match : watched);
        if (!display.get().scoreboard() || !settings.get(player.getUniqueId()).scoreboard()) {
            board.scoreboard.clearSlot(DisplaySlot.SIDEBAR);
            return;
        }
        Map<String, String> values = new LinkedHashMap<>(global);
        values.put("player", player.getName());
        values.put("ping", String.valueOf(player.getPing()));
        values.put("party", parties.party(player).map(party -> party.size() + "/" + party.maxSize()).orElse(null));
        values.put("clan", clanTag.apply(player.getUniqueId()));
        Message lines;
        if (match != null) {
            lines = switch (match.mode()) {
                case SOLO, BOT -> Message.SCOREBOARD_MATCH;
                case FFA -> Message.SCOREBOARD_MATCH_FFA;
                default -> Message.SCOREBOARD_MATCH_TEAM;
            };
            matchValues(player, match, values);
        } else if (watched != null) {
            lines = Message.SCOREBOARD_SPECTATOR;
            spectatorValues(watched, values);
        } else if (queues.queued(player.getUniqueId()).isPresent()) {
            lines = Message.SCOREBOARD_QUEUE;
            queueValues(player, values);
        } else {
            lines = Message.SCOREBOARD_LOBBY;
        }
        render(board, messages.raw(Message.SCOREBOARD_TITLE), messages.raw(lines), values);
        board.sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);
    }

    private void matchValues(Player player, Match match, Map<String, String> values) {
        Match.Participant self = match.participant(player.getUniqueId());
        List<String> opponents = new ArrayList<>();
        List<String> pings = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            if (participant.team() != self.team()) {
                opponents.add(participant.name());
                Player online = Bukkit.getPlayer(participant.uuid());
                pings.add(online == null ? "-" : String.valueOf(online.getPing()));
            }
        }
        values.put("kit", match.kit().kit().displayName());
        values.put("opponent", String.join(", ", opponents));
        values.put("opponent_ping", String.join(", ", pings));
        List<String> mates = new ArrayList<>();
        for (Match.Participant participant : match.participants()) {
            if (participant.team() == self.team() && participant != self && !participant.hasLeft()) {
                mates.add(participant.name());
            }
        }
        values.put("team", mates.isEmpty() ? "-" : String.join(", ", mates));
        values.put("opponents_left", String.valueOf(match.opponentsStanding(player.getUniqueId())));
        values.put("alive", String.valueOf(match.standing()));
        values.put("mode", messages.raw(MatchService.modeLabel(match.mode())));
        values.put("hits", String.valueOf(self.stats().hits()));
        values.put("combo", String.valueOf(self.stats().combo()));
        long now = System.currentTimeMillis();
        long fought = match.fightStartedAt() == 0 ? 0 : now - match.fightStartedAt();
        values.put("timer", MatchSummary.duration(fought));
        long limit = match.kit().kit().rules().maxDuration().toMillis();
        values.put("remaining", MatchSummary.duration(Math.max(0, limit - fought)));
        values.put("score", match.score());
        values.put("round", String.valueOf(match.core().round()));
        if (match.core().roundsToWin() <= 1) {
            values.put("score", null);
        }
        values.put("potions", hasSplashPotions(match) ? String.valueOf(countSplashPotions(player)) : null);
    }

    private void spectatorValues(Match match, Map<String, String> values) {
        List<Match.Participant> fighters = List.copyOf(match.participants());
        values.put("kit", match.kit().kit().displayName());
        for (int i = 0; i < 2 && i < fighters.size(); i++) {
            Match.Participant fighter = fighters.get(i);
            Player online = Bukkit.getPlayer(fighter.uuid());
            String key = i == 0 ? "first" : "second";
            values.put(key, fighter.name());
            values.put(key + "_health", online == null ? "-" : MatchSummary.hearts(online.getHealth()));
        }
        long fought = match.fightStartedAt() == 0 ? 0 : System.currentTimeMillis() - match.fightStartedAt();
        values.put("timer", MatchSummary.duration(fought));
    }

    private void queueValues(Player player, Map<String, String> values) {
        QueueService.Queued queued = queues.queued(player.getUniqueId()).orElseThrow();
        values.put("kit", kits.kit(queued.kit()).map(kit -> kit.kit().displayName()).orElse(queued.kit()));
        values.put("mode", messages.raw(queued.type() == QueueService.Type.DUO ? Message.MODE_DUO
                : queued.ranked() ? Message.STATS_MODE_RANKED : Message.STATS_MODE_UNRANKED));
        values.put("time", MatchSummary.duration(System.currentTimeMillis() - queued.joinedAt()));
        values.put("range", queued.ranked() ? String.valueOf(queues.range(player.getUniqueId())) : null);
    }

    /** Renders title and lines; lines with a placeholder that has no value (null) are left out. */
    private void render(Board board, String titleText, String linesText, Map<String, String> values) {
        TagResolver.Builder resolver = TagResolver.builder();
        for (Map.Entry<String, String> value : values.entrySet()) {
            if (value.getValue() != null) {
                // Kit names may carry MiniMessage; everything else is plain text.
                resolver.resolver("kit".equals(value.getKey()) || "mode".equals(value.getKey())
                        ? MessageService.formatted(value.getKey(), value.getValue())
                        : Placeholder.unparsed(value.getKey(), value.getValue()));
            }
        }
        TagResolver placeholders = resolver.build();
        Component title = rendered(titleText, values, () -> messages.format(titleText, placeholders));
        if (!title.equals(board.title)) {
            board.sidebar.displayName(title);
            board.title = title;
        }
        List<Component> lines = new ArrayList<>();
        for (String line : linesText.split("\n", -1)) {
            if (lines.size() < MAX_LINES && !usesMissingValue(line, values)) {
                lines.add(rendered(line, values, () -> messages.format(line, placeholders)));
            }
        }
        for (int i = 0; i < MAX_LINES; i++) {
            String entry = "kumite-" + i;
            if (i < lines.size()) {
                Component line = lines.get(i);
                if (i >= board.lines.size() || !line.equals(board.lines.get(i))) {
                    var score = board.sidebar.getScore(entry);
                    score.setScore(MAX_LINES - i);
                    score.customName(line);
                }
            } else if (i < board.lines.size()) {
                board.scoreboard.resetScores(entry);
            }
        }
        board.lines.clear();
        board.lines.addAll(lines);
    }

    /** A line rendered earlier in this round with the same values, or a freshly rendered one. */
    private Component rendered(String template, Map<String, String> values, Supplier<Component> render) {
        StringBuilder key = new StringBuilder(template);
        Matcher matcher = TAG.matcher(template);
        while (matcher.find()) {
            key.append('\u0000').append(values.get(matcher.group(1)));
        }
        return rendered.computeIfAbsent(key.toString(), unused -> render.get());
    }

    private static boolean usesMissingValue(String line, Map<String, String> values) {
        Matcher matcher = TAG.matcher(line);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (values.containsKey(name) && values.get(name) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * The health below the name of everyone in the viewer's match (fighters and spectators see it). A dummy objective
     * that Kumite fills itself: the server's own health criterion only reports after the first change and can't be
     * set, so a fresh match would show 0.
     */
    private void updateHealth(Board board, Match match) {
        boolean show = match != null && display.get().healthBelowName();
        if (show && board.health == null) {
            board.health = board.scoreboard.registerNewObjective("kumite_health", Criteria.DUMMY,
                    messages.render(Message.SCOREBOARD_HEALTH), RenderType.INTEGER);
            board.health.setDisplaySlot(DisplaySlot.BELOW_NAME);
            board.healthShown.clear();
        } else if (!show && board.health != null) {
            board.health.unregister();
            board.health = null;
            board.healthShown.clear();
        }
        if (!show) {
            return;
        }
        for (Match.Participant participant : match.participants()) {
            Player fighter = Bukkit.getPlayer(participant.uuid());
            if (fighter != null) {
                int health = (int) Math.ceil(fighter.getHealth() + fighter.getAbsorptionAmount());
                Integer shown = board.healthShown.put(fighter.getName(), health);
                if (shown == null || shown != health) {
                    board.health.getScore(fighter.getName()).setScore(health);
                }
            }
        }
    }

    /** Every other tick: health changes show up right away (only changed values are sent). */
    private void updateHealthScores() {
        for (Map.Entry<UUID, Board> entry : boards.entrySet()) {
            Board board = entry.getValue();
            if (board.health != null) {
                Match match = matches.match(entry.getKey());
                updateHealth(board, match != null ? match : matches.spectating(entry.getKey()));
            }
        }
    }

    private void tablist(Player player, Map<String, String> global) {
        Map<String, String> values = new HashMap<>(global);
        values.put("ping", String.valueOf(player.getPing()));
        values.put("player", player.getName());
        TagResolver.Builder resolver = TagResolver.builder();
        values.forEach((key, value) -> resolver.resolver(Placeholder.unparsed(key, value)));
        TagResolver placeholders = resolver.build();
        // The "\u0001" keeps header and footer apart from sidebar lines with the same text.
        player.sendPlayerListHeaderAndFooter(
                rendered("\u0001" + messages.raw(Message.TABLIST_HEADER), values,
                        () -> messages.render(Message.TABLIST_HEADER, placeholders)),
                rendered("\u0001" + messages.raw(Message.TABLIST_FOOTER), values,
                        () -> messages.render(Message.TABLIST_FOOTER, placeholders)));
    }

    private static boolean hasSplashPotions(Match match) {
        for (ItemStack item : match.kit().contents()) {
            if (item != null && item.getType() == Material.SPLASH_POTION) {
                return true;
            }
        }
        return false;
    }

    private static int countSplashPotions(Player player) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.SPLASH_POTION) {
                count += item.getAmount();
            }
        }
        return count;
    }
}
