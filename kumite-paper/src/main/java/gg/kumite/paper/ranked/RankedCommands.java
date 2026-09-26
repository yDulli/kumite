package gg.kumite.paper.ranked;

import static gg.kumite.paper.message.MessageService.formatted;
import static gg.kumite.paper.message.MessageService.placeholder;
import static gg.kumite.paper.message.MessageService.runCommand;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.rating.PlayerRating;
import gg.kumite.core.stats.KitStats;
import gg.kumite.paper.Permissions;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.CommandSupport;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.LoadedKit;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.message.Message;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.MatchRepository;
import gg.kumite.paper.storage.PlayerRepository;
import gg.kumite.paper.storage.RatingRepository;
import gg.kumite.paper.storage.Season;
import gg.kumite.paper.storage.StatsRepository;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /stats [player]}, {@code /leaderboard [kit]} and the admin commands {@code /kumite season …}.
 */
public final class RankedCommands {

    private static final int HISTORY = 7;
    private static final long CONFIRM_MILLIS = 30_000;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    /** A season change waiting for confirmation. {@code name} is null for "end". */
    private record Pending(String name, long expiresAt) {
    }

    private final RatingService ratings;
    private final SeasonService seasons;
    private final LeaderboardService leaderboards;
    private final RankedDisplay display;
    private final KitService kits;
    private final PlayerRepository players;
    private final StatsRepository stats;
    private final RatingRepository ratingRepository;
    private final MatchRepository matches;
    private final MessageService messages;
    private final MenuLayouts menus;
    private final PaperScheduler scheduler;
    private final KumiteLogger log;
    private final CommandSupport support;
    private final Map<String, Pending> pending = new HashMap<>();

    public RankedCommands(RatingService ratings, SeasonService seasons, LeaderboardService leaderboards,
                          RankedDisplay display, KitService kits, PlayerRepository players, StatsRepository stats,
                          RatingRepository ratingRepository, MatchRepository matches, MessageService messages,
                          MenuLayouts menus, PaperScheduler scheduler, KumiteLogger log) {
        this.ratings = ratings;
        this.seasons = seasons;
        this.leaderboards = leaderboards;
        this.display = display;
        this.kits = kits;
        this.players = players;
        this.stats = stats;
        this.ratingRepository = ratingRepository;
        this.matches = matches;
        this.messages = messages;
        this.menus = menus;
        this.scheduler = scheduler;
        this.log = log;
        this.support = new CommandSupport(messages);
    }

    public List<CommandRegistration> commands() {
        return List.of(
                new CommandRegistration(Commands.literal("stats")
                        .requires(source -> source.getSender().hasPermission(Permissions.USE))
                        .executes(context -> support.withPlayer(context, player -> openStats(player,
                                player.getUniqueId(), player.getName())))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSupport.suggest(builder, Bukkit.getOnlinePlayers()
                                        .stream().map(Player::getName).toList()))
                                .executes(this::stats))
                        .build(), "Show a player's statistics and latest matches"),
                new CommandRegistration(Commands.literal("leaderboard")
                        .requires(source -> source.getSender().hasPermission(Permissions.USE))
                        .executes(context -> support.withPlayer(context, player -> openLeaderboard(player, null)))
                        .then(Commands.argument("kit", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSupport.suggest(builder, rankedKits().stream()
                                        .map(LoadedKit::id).toList()))
                                .executes(context -> support.withPlayer(context, player -> openLeaderboard(player,
                                        StringArgumentType.getString(context, "kit").toLowerCase(Locale.ROOT)))))
                        .build(), "Show the best players of a kit"));
    }

    // ─── /stats ───────────────────────────────────────────────────────────────

    private int stats(CommandContext<CommandSourceStack> context) {
        return support.withPlayer(context, viewer -> {
            String name = StringArgumentType.getString(context, "player");
            Player online = Bukkit.getPlayerExact(name);
            if (online != null) {
                openStats(viewer, online.getUniqueId(), online.getName());
                return;
            }
            players.find(name).whenCompleteAsync((found, error) -> {
                if (error != null || found.isEmpty()) {
                    messages.send(viewer, Message.STATS_UNKNOWN_PLAYER, placeholder("player", name));
                } else {
                    openStats(viewer, found.get().uuid(), found.get().name());
                }
            }, scheduler.syncExecutor());
        });
    }

    private void openStats(Player viewer, UUID target, String name) {
        Season season = seasons.active().orElse(null);
        boolean cached = ratings.isLoaded(target);
        CompletableFuture<Map<String, KitStats>> kitStats = cached
                ? CompletableFuture.completedFuture(ratings.stats(target)) : stats.load(target);
        CompletableFuture<Map<String, PlayerRating>> kitRatings;
        if (season == null) {
            kitRatings = CompletableFuture.completedFuture(Map.of());
        } else if (cached) {
            Map<String, PlayerRating> current = new HashMap<>();
            for (LoadedKit kit : rankedKits()) {
                PlayerRating rating = ratings.rating(target, kit.id());
                if (rating.games() > 0 || rating.placementsLeft() < ratings.placements()) {
                    current.put(kit.id(), rating);
                }
            }
            kitRatings = CompletableFuture.completedFuture(current);
        } else {
            kitRatings = ratingRepository.load(target, season.id());
        }
        record Parts(Map<String, KitStats> stats, Map<String, PlayerRating> ratings) {
        }
        kitStats.thenCombine(kitRatings, Parts::new)
                .thenCombine(matches.history(target, HISTORY), (parts, history) ->
                        new PlayerProfile(target, name, parts.stats(), parts.ratings(), season, history))
                .whenCompleteAsync((profile, error) -> {
                    if (error != null) {
                        log.warn("Could not load the stats of " + name + ": " + error.getMessage());
                        messages.send(viewer, Message.STATS_UNKNOWN_PLAYER, placeholder("player", name));
                        return;
                    }
                    if (viewer.isOnline()) {
                        StatsMenu menu = new StatsMenu(profile, kits, messages, menus.get("stats"), display, leaderboards,
                                viewer.getUniqueId().equals(profile.uuid()));
                        menu.open(viewer);
                        // Leaderboard positions arrive shortly after; show them when they do.
                        scheduler.runForEntityLater(viewer, () -> menu.refresh(viewer), null, 10);
                    }
                }, scheduler.syncExecutor());
    }

    // ─── /leaderboard ─────────────────────────────────────────────────────────

    private void openLeaderboard(Player viewer, String kitId) {
        Season season = seasons.active().orElse(seasons.all().isEmpty() ? null : seasons.all().getLast());
        List<LoadedKit> ranked = rankedKits();
        if (season == null || ranked.isEmpty()) {
            messages.send(viewer, Message.LEADERBOARD_NOTHING);
            return;
        }
        LeaderboardMenus.Context context = new LeaderboardMenus.Context(ranked, seasons, leaderboards, ratings,
                display, messages, menus);
        if (kitId == null) {
            new LeaderboardMenus.Kits(context, season, viewer).open(viewer);
            return;
        }
        LoadedKit kit = ranked.stream().filter(candidate -> candidate.id().equals(kitId)).findFirst().orElse(null);
        if (kit == null) {
            messages.send(viewer, Message.RANKED_NOT_RANKED_KIT, formatted("kit", kitId));
            return;
        }
        new LeaderboardMenus.Board(context, kit, season, viewer).open(viewer);
    }

    private List<LoadedKit> rankedKits() {
        return kits.kits().stream().filter(kit -> kit.kit().ranked()).toList();
    }

    // ─── /kumite season ───────────────────────────────────────────────────────

    /** {@code /kumite season info|start <name>|end|confirm}. */
    public LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("season")
                .executes(this::info)
                .then(Commands.literal("info").executes(this::info))
                .then(Commands.literal("start").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(this::requestStart)))
                .then(Commands.literal("end").executes(this::requestEnd))
                .then(Commands.literal("confirm").executes(this::confirm));
    }

    private int info(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Season active = seasons.active().orElse(null);
        if (active == null) {
            messages.send(sender, Message.SEASON_NONE_ACTIVE);
        } else {
            long days = (System.currentTimeMillis() - active.startsAt()) / 86_400_000L;
            messages.send(sender, Message.SEASON_INFO, placeholder("season", active.name()),
                    placeholder("started", DATE.format(Instant.ofEpochMilli(active.startsAt()))),
                    placeholder("days", days));
        }
        for (Season season : seasons.all()) {
            if (!season.active()) {
                messages.send(sender, Message.SEASON_INFO_PAST, placeholder("season", season.name()),
                        placeholder("from", DATE.format(Instant.ofEpochMilli(season.startsAt()))),
                        placeholder("to", season.endsAt() == null ? "-" : DATE.format(Instant.ofEpochMilli(season.endsAt()))));
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private int requestStart(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = StringArgumentType.getString(context, "name").strip();
        if (!SeasonService.isValidName(name)) {
            messages.send(sender, Message.SEASON_INVALID_NAME);
            return 0;
        }
        pending.put(sender.getName(), new Pending(name, System.currentTimeMillis() + CONFIRM_MILLIS));
        messages.send(sender, Message.SEASON_START_CONFIRM, placeholder("season", name),
                placeholder("current", seasons.active().map(Season::name).orElse("-")),
                runCommand("confirm", "/kumite season confirm"));
        return Command.SINGLE_SUCCESS;
    }

    private int requestEnd(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Season active = seasons.active().orElse(null);
        if (active == null) {
            messages.send(sender, Message.SEASON_NONE_ACTIVE);
            return 0;
        }
        pending.put(sender.getName(), new Pending(null, System.currentTimeMillis() + CONFIRM_MILLIS));
        messages.send(sender, Message.SEASON_END_CONFIRM, placeholder("season", active.name()),
                runCommand("confirm", "/kumite season confirm"));
        return Command.SINGLE_SUCCESS;
    }

    private int confirm(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Pending request = pending.remove(sender.getName());
        if (request == null || request.expiresAt() < System.currentTimeMillis()) {
            messages.send(sender, Message.SEASON_NOTHING_TO_CONFIRM);
            return 0;
        }
        if (request.name() == null) {
            seasons.end().whenComplete((ended, error) -> {
                if (error != null) {
                    log.error("Ending the season failed", error);
                    messages.send(sender, Message.SEASON_FAILED, placeholder("reason", String.valueOf(error.getMessage())));
                    return;
                }
                ended.ifPresent(season -> {
                    log.info(sender.getName() + " ended season " + season.name());
                    leaderboards.clear();
                    Bukkit.getOnlinePlayers().forEach(player -> messages.send(player, Message.SEASON_ENDED_BROADCAST,
                            placeholder("season", season.name())));
                    if (!(sender instanceof Player)) {
                        messages.send(sender, Message.SEASON_ENDED_BROADCAST, placeholder("season", season.name()));
                    }
                });
            });
            return Command.SINGLE_SUCCESS;
        }
        seasons.start(request.name()).whenComplete((started, error) -> {
            if (error != null) {
                log.error("Starting the season failed", error);
                messages.send(sender, Message.SEASON_FAILED, placeholder("reason", String.valueOf(error.getMessage())));
                return;
            }
            log.info(sender.getName() + " started season " + started.season().name() + " (" + started.copiedRatings()
                    + " rating(s) carried over with the soft reset)");
            leaderboards.clear();
            messages.send(sender, Message.SEASON_STARTED, placeholder("season", started.season().name()),
                    placeholder("ratings", started.copiedRatings()));
            Bukkit.getOnlinePlayers().forEach(player -> messages.send(player, Message.SEASON_STARTED_BROADCAST,
                    placeholder("season", started.season().name())));
        });
        return Command.SINGLE_SUCCESS;
    }
}
