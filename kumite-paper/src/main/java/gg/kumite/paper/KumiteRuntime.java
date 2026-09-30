package gg.kumite.paper;

import gg.kumite.api.KumiteApi;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.arena.ArenaCommands;
import gg.kumite.paper.arena.ArenaDraftService;
import gg.kumite.paper.arena.ArenaListener;
import gg.kumite.paper.arena.ArenaService;
import gg.kumite.paper.arena.ArenaTestService;
import gg.kumite.paper.bot.BotCommands;
import gg.kumite.paper.bot.BotMenus;
import gg.kumite.paper.bot.BotService;
import gg.kumite.paper.chat.ChatListener;
import gg.kumite.paper.clan.ClanCommands;
import gg.kumite.paper.clan.ClanListener;
import gg.kumite.paper.clan.ClanMenus;
import gg.kumite.paper.clan.ClanService;
import gg.kumite.paper.clan.ClanWarService;
import gg.kumite.paper.event.EventCommands;
import gg.kumite.paper.event.EventService;
import gg.kumite.paper.command.CommandRegistration;
import gg.kumite.paper.command.KumiteCommand;
import gg.kumite.paper.config.ConfigException;
import gg.kumite.paper.config.ConfigService;
import gg.kumite.paper.config.HotbarSettings;
import gg.kumite.paper.config.KumiteConfig;
import gg.kumite.paper.config.LoadedConfig;
import gg.kumite.paper.config.RankedSettings;
import gg.kumite.paper.display.HologramCommands;
import gg.kumite.paper.display.HologramService;
import gg.kumite.paper.display.ScoreboardService;
import gg.kumite.paper.duel.DuelService;
import gg.kumite.paper.hook.KumiteExpansion;
import gg.kumite.paper.hook.PlaceholderText;
import gg.kumite.paper.kit.KitCommands;
import gg.kumite.paper.kit.KitEditor;
import gg.kumite.paper.kit.KitLayoutService;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.kit.Loadouts;
import gg.kumite.paper.lobby.HotbarService;
import gg.kumite.paper.lobby.LobbyCommands;
import gg.kumite.paper.lobby.LobbyListener;
import gg.kumite.paper.lobby.LobbyService;
import gg.kumite.paper.lobby.VisibilityService;
import gg.kumite.paper.match.MatchCommands;
import gg.kumite.paper.match.MatchListener;
import gg.kumite.paper.match.MatchService;
import gg.kumite.paper.menu.MenuLayouts;
import gg.kumite.paper.menu.MenuListener;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.party.PartyCommands;
import gg.kumite.paper.party.PartyFights;
import gg.kumite.paper.party.PartyListener;
import gg.kumite.paper.party.PartyMenus;
import gg.kumite.paper.party.PartyService;
import gg.kumite.paper.player.PlayerListener;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.player.SettingsCommand;
import gg.kumite.paper.player.SettingsService;
import gg.kumite.paper.queue.QueueService;
import gg.kumite.paper.ranked.LeaderboardService;
import gg.kumite.paper.ranked.RankedCommands;
import gg.kumite.paper.ranked.RankedDisplay;
import gg.kumite.paper.ranked.RatingService;
import gg.kumite.paper.ranked.SeasonService;
import gg.kumite.paper.scheduler.BukkitTaskScheduler;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.ClanRepository;
import gg.kumite.paper.storage.EventRepository;
import gg.kumite.paper.storage.Database;
import gg.kumite.paper.storage.KitLayoutRepository;
import gg.kumite.paper.storage.MatchRepository;
import gg.kumite.paper.storage.MigrationRunner;
import gg.kumite.paper.storage.Migrations;
import gg.kumite.paper.storage.PlayerRepository;
import gg.kumite.paper.storage.RatingRepository;
import gg.kumite.paper.storage.SeasonRepository;
import gg.kumite.paper.storage.SettingsRepository;
import gg.kumite.paper.storage.StatsRepository;
import gg.kumite.paper.storage.StorageSettings;
import gg.kumite.paper.util.BundledResources;
import gg.kumite.paper.web.LiveSnapshots;
import gg.kumite.paper.web.PaperWebData;
import gg.kumite.paper.web.WebCommands;
import gg.kumite.paper.web.WebService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;

/**
 * Composition root: creates and wires every service on startup and tears them down in reverse order on shutdown.
 * No service is static; everything is passed in through constructors.
 */
public final class KumiteRuntime {

    /** The services that take part in reload and shutdown. */
    private record Services(PlayerStateService states, KitService kits, ArenaService arenas,
                            ArenaDraftService arenaDrafts, LobbyService lobby, MatchService matches,
                            QueueService queues, DuelService duels, RatingService ratings,
                            ScoreboardService scoreboards, HologramService holograms, PartyService parties,
                            ClanService clans, ClanWarService clanWars, EventService events, BotService bots,
                            WebService web,
                            MenuLayouts menus,
                            AtomicReference<HotbarSettings> hotbar,
                            AtomicReference<Runnable> placeholders) {
    }

    private final KumitePlugin plugin;
    private final KumiteLogger log;
    private final BuildInfo buildInfo;
    private final ConfigService configService;
    private final MessageService messages;
    private final Database database;
    private final ExecutorService io;
    private final PaperScheduler scheduler;
    private final Services services;
    private final AtomicReference<KumiteConfig> config;
    private final AtomicReference<RankedSettings> ranked;
    private final AtomicBoolean reloading = new AtomicBoolean();

    private KumiteRuntime(KumitePlugin plugin, KumiteLogger log, BuildInfo buildInfo, ConfigService configService,
                          MessageService messages, Database database, ExecutorService io, PaperScheduler scheduler,
                          Services services, AtomicReference<KumiteConfig> config,
                          AtomicReference<RankedSettings> ranked) {
        this.plugin = plugin;
        this.log = log;
        this.buildInfo = buildInfo;
        this.configService = configService;
        this.messages = messages;
        this.database = database;
        this.io = io;
        this.scheduler = scheduler;
        this.services = services;
        this.config = config;
        this.ranked = ranked;
    }

    /**
     * Starts Kumite. Runs on the main thread during server startup, so the blocking config, database and file
     * initialisation is acceptable here (no player is online and no tick is delayed).
     */
    static KumiteRuntime start(KumitePlugin plugin) throws StartupException {
        long started = System.nanoTime();
        KumiteLogger log = new KumiteLogger(plugin.getLogger());
        BuildInfo buildInfo = BuildInfo.load(KumiteRuntime.class.getClassLoader());
        BundledResources resources = new BundledResources(KumiteRuntime.class.getClassLoader());
        Path dataFolder = plugin.getDataFolder().toPath();

        ConfigService configService = new ConfigService(dataFolder, resources, log);
        LoadedConfig loaded;
        try {
            loaded = configService.load();
        } catch (ConfigException e) {
            throw new StartupException(e.getMessage(), e);
        }
        loaded.warnings().forEach(log::warn);
        AtomicReference<KumiteConfig> config = new AtomicReference<>(loaded.config());
        AtomicReference<RankedSettings> ranked = new AtomicReference<>(loaded.ranked());
        log.setDebugCategories(config.get().debug().active());

        Database database = openDatabase(config.get().storage(), resources, log);
        ExecutorService io = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Kumite-IO");
            thread.setDaemon(true);
            return thread;
        });
        PaperScheduler scheduler = new BukkitTaskScheduler(plugin);
        MessageService messages = new MessageService(loaded.messages());
        PlayerStateService states = new PlayerStateService();

        MenuLayouts menus = new MenuLayouts(loaded.menus());
        AtomicReference<HotbarSettings> hotbarSettings = new AtomicReference<>(loaded.hotbar());

        PlayerRepository players = new PlayerRepository(database);
        SettingsService settings = new SettingsService(new SettingsRepository(database, players),
                () -> config.get().playerSettings(), scheduler, log);
        KitLayoutService layouts = new KitLayoutService(new KitLayoutRepository(database, players), log);
        KitService kits = new KitService(dataFolder, io, scheduler, log);
        kits.setKnockbackProfiles(loaded.knockback());
        kits.loadBlocking().forEach(log::warn);
        Loadouts loadouts = new Loadouts(kits, layouts, settings);
        KitEditor editor = new KitEditor(kits, layouts, loadouts, settings, states, messages, menus, scheduler, log);
        KitCommands kitCommands = new KitCommands(kits, layouts, editor, messages, log);

        ArenaService arenas = new ArenaService(plugin, config.get().arenas(), dataFolder, io, scheduler, log);
        try {
            arenas.start().forEach(log::warn);
        } catch (IOException e) {
            database.close();
            throw new StartupException("Arena world: " + e.getMessage(), e);
        }
        ArenaDraftService arenaDrafts = new ArenaDraftService(plugin, arenas, messages, scheduler, log);
        ArenaTestService arenaTests = new ArenaTestService(arenas, states, messages, log);
        ArenaCommands arenaCommands = new ArenaCommands(arenas, arenaDrafts, arenaTests, messages, log);

        HotbarService hotbar = new HotbarService(hotbarSettings::get, messages);
        PartyService parties = new PartyService(messages, scheduler, () -> config.get().party(), log);
        parties.start();
        LobbyService lobby = new LobbyService(dataFolder, io, () -> config.get().lobby(), states, parties, hotbar,
                arenas::world, log);
        lobby.loadBlocking();
        RatingRepository ratingRepository = new RatingRepository(database);
        StatsRepository statsRepository = new StatsRepository(database);
        MatchRepository matchRepository = new MatchRepository(database, players, ratingRepository, statsRepository);
        SeasonService seasons = new SeasonService(new SeasonRepository(database, ratingRepository), ratingRepository, kits,
                ranked::get, scheduler, log);
        ClanRepository clanRepository = new ClanRepository(database, players);
        try {
            seasons.startBlocking();
        } catch (SQLException e) {
            database.close();
            throw new StartupException("Seasons: " + e.getMessage(), e);
        }
        RatingService ratings = new RatingService(ratingRepository, statsRepository, matchRepository, seasons, ranked::get,
                scheduler, log);
        ratings.start();
        LeaderboardService leaderboards = new LeaderboardService(ratingRepository, ranked::get, scheduler, log);
        seasons.onChange(leaderboards::clear);
        RankedDisplay display = new RankedDisplay(messages, ratings);
        MatchService matches = new MatchService(plugin, arenas, kits, loadouts, settings, states, lobby, messages,
                matchRepository, ratings, seasons, leaderboards, display, scheduler, () -> config.get().matches(), log);
        matches.start();
        QueueService queues = new QueueService(kits, matches, ratings, seasons, display, states, parties, messages,
                menus, scheduler, () -> config.get().matches(), ranked::get, log);
        queues.start();
        DuelService duels = new DuelService(kits, matches, states, parties, settings, messages, menus, scheduler,
                () -> config.get().matches(), log);
        duels.start();
        MatchCommands matchCommands = new MatchCommands(matches, queues, duels, kits, matchRepository, messages,
                scheduler, menus, log);
        LobbyCommands lobbyCommands = new LobbyCommands(lobby, messages, log);
        RankedCommands rankedCommands = new RankedCommands(ratings, seasons, leaderboards, display, kits, players,
                statsRepository, ratingRepository, matchRepository, messages, menus, scheduler, log);
        SettingsCommand settingsCommand = new SettingsCommand(settings, messages, menus);
        PartyFights partyFights = new PartyFights(parties, matches, states, messages, log);
        PartyMenus partyMenus = new PartyMenus(parties, partyFights, queues, duels, kits, messages, menus);
        PartyCommands partyCommands = new PartyCommands(parties, partyFights, partyMenus, kits, messages);
        BotService bots = new BotService(matches, kits, states, parties, messages, scheduler, () -> config.get().bots(),
                log);
        bots.start();
        BotCommands botCommands = new BotCommands(bots, new BotMenus(bots, messages, menus), kits, messages);
        ClanService clans = new ClanService(clanRepository, seasons, messages, scheduler, () -> config.get().clans(), log);
        clans.start();
        seasons.onChange(() -> guarded(log, "refresh the clan strengths", clans::refreshStrength));
        ClanWarService clanWars = new ClanWarService(clans, clanRepository, matches, states, parties, messages, scheduler,
                () -> config.get().clans(), log);
        clanWars.start();
        ClanCommands clanCommands = new ClanCommands(clans, clanWars, new ClanMenus(clans, messages, menus), kits,
                messages);
        EventRepository eventRepository = new EventRepository(database);
        EventService events = new EventService(matches, states, parties, ratings, eventRepository, messages, scheduler,
                () -> config.get().events(), log);
        events.start();
        // /leave while waiting for the next event fight leaves the event.
        matchCommands.addLeaveHandler(player -> events.leave(player, false));
        EventCommands eventCommands = new EventCommands(events, kits, matches, messages);

        ScoreboardService scoreboards = new ScoreboardService(settings, matches, queues, seasons, kits, parties,
                messages, () -> config.get().display(), scheduler, clans::tagOf, clans::nameTag);
        clans.onChange(player -> guarded(log, "update the clan name tags", scoreboards::refreshNameTags));
        scoreboards.start();
        VisibilityService visibility = new VisibilityService(plugin, lobby, settings);
        HologramService holograms = new HologramService(dataFolder, io, leaderboards, seasons, kits, display, messages,
                scheduler, log);
        holograms.start();
        HologramCommands hologramCommands = new HologramCommands(holograms, kits, messages, log);
        // The web pages read from their own threads: kits are copied for them, texts come as plain text.
        LiveSnapshots live = new LiveSnapshots(matches, queues, kits);
        scheduler.runSyncTimer(() -> guarded(log, "take the live snapshot for the web pages", live::update), 20, 20);
        PaperWebData webData = new PaperWebData(kits, seasons, leaderboards, players, ratingRepository, statsRepository,
                matchRepository, ranked::get, () -> config.get().web().name(), messages::language, live::get, clans,
                clanRepository, events::live, eventRepository);
        WebService web = new WebService(webData, (message, placeholders) ->
                PlainTextComponentSerializer.plainText().serialize(messages.render(message, placeholders)), log);
        web.apply(config.get().web());
        WebCommands webCommands = new WebCommands(() -> config.get().web(), messages);
        // Admins may change kits without a reload: keep the web copy fresh.
        scheduler.runSyncTimer(() -> guarded(log, "refresh the kits of the web pages", web::refresh), 600, 600);
        // A new activity changes the hotbar, the sidebar and who is in the lobby. These run in the middle of match
        // and queue transitions, so a failure here is logged and never stops the transition.
        states.onChange(player -> guarded(log, "update the display of " + player.getName(), () -> {
            lobby.refreshHotbar(player);
            visibility.refresh(player);
            scoreboards.refresh(player);
        }));
        settings.onChange((player, changed) -> guarded(log, "apply the settings of " + player.getName(), () -> {
            visibility.refresh(player);
            scoreboards.refresh(player);
        }));
        // Joining or leaving a party changes the hotbar, the sidebar and a waiting 2v2 group.
        parties.onChange(id -> guarded(log, "apply a party change", () -> {
            queues.partyChanged(id);
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                lobby.refreshHotbar(player);
                scoreboards.refresh(player);
            }
        }));
        AtomicReference<Runnable> placeholders = new AtomicReference<>();
        BiFunction<Player, String, String> placeholderText = (player, text) -> text;
        if (plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholders.set(KumiteExpansion.install(buildInfo.version(), ratings, seasons, leaderboards, queues,
                    clans));
            placeholderText = PlaceholderText::apply;
            log.info("PlaceholderAPI found: %kumite_...% placeholders are available");
        }

        KumiteRuntime runtime = new KumiteRuntime(plugin, log, buildInfo, configService, messages, database, io,
                scheduler, new Services(states, kits, arenas, arenaDrafts, lobby, matches, queues, duels, ratings,
                scoreboards, holograms, parties, clans, clanWars, events, bots, web, menus, hotbarSettings,
                placeholders), config, ranked);
        runtime.registerListeners(
                new MenuListener(scheduler, menus),
                new PlayerListener(players, layouts, ratings, settings, states, lobby, () -> config.get().lobby(),
                        scoreboards, visibility, log),
                new LobbyListener(lobby, hotbar),
                visibility,
                new ArenaListener(arenas, messages),
                arenaDrafts,
                new MatchListener(matches, messages, scheduler, bots::participantOf),
                bots,
                duels,
                events,
                new PartyListener(parties, scheduler),
                new ClanListener(clans, scheduler),
                new ChatListener(messages, scheduler, () -> config.get().chat(), placeholderText, clans::chatTag));
        KumiteCommand kumite = new KumiteCommand(runtime,
                List.of(kitCommands.admin(), arenaCommands.admin(), lobbyCommands.admin(), rankedCommands.admin(),
                        hologramCommands.admin()));
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(kumite.build(), "Manage Kumite", List.of());
            event.registrar().register(kitCommands.kitEditor(), "Arrange your kit items", List.of());
            for (CommandRegistration command : matchCommands.commands()) {
                event.registrar().register(command.node(), command.description(), List.of());
            }
            for (CommandRegistration command : rankedCommands.commands()) {
                event.registrar().register(command.node(), command.description(), List.of());
            }
            for (CommandRegistration command : List.of(settingsCommand.command(), partyCommands.command(),
                    clanCommands.command(), eventCommands.command(), botCommands.command(),
                    webCommands.command())) {
                event.registrar().register(command.node(), command.description(), List.of());
            }
        });
        plugin.getServer().getServicesManager()
                .register(KumiteApi.class, new KumiteApiImpl(buildInfo.version()), plugin, ServicePriority.Normal);
        // Players who were online during a /reload still need their data.
        Bukkit.getOnlinePlayers().forEach(player -> {
            layouts.load(player.getUniqueId());
            ratings.load(player.getUniqueId());
            settings.load(player.getUniqueId());
            lobby.refreshHotbar(player);
        });
        arenas.warmAll();

        long millis = (System.nanoTime() - started) / 1_000_000;
        log.info("Kumite " + buildInfo.version() + " ready in " + millis + " ms · " + kits.kits().size() + " kit(s) · "
                + arenas.arenas().size() + " arena(s) · language " + messages.language() + " · Practice, perfected.");
        return runtime;
    }

    private static void guarded(KumiteLogger log, String action, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            log.error("Could not " + action, e);
        }
    }

    private static Database openDatabase(StorageSettings settings, BundledResources resources, KumiteLogger log)
            throws StartupException {
        Database database;
        try {
            database = Database.open(settings, log);
        } catch (SQLException e) {
            throw new StartupException("Storage: " + e.getMessage(), e);
        }
        try {
            MigrationRunner runner = new MigrationRunner(database.dialect(), settings.tablePrefix(), resources::read, log);
            MigrationRunner.Result result = database.withConnection(connection -> runner.migrate(connection, Migrations.ALL));
            String migrations = result.applied().isEmpty()
                    ? "up to date"
                    : result.applied().size() + " migration(s) applied";
            log.info("Storage: " + settings.describe() + " · schema v" + result.schemaVersion() + " · " + migrations);
            log.debug(DebugCategory.STORAGE, () -> "Database server: " + database.serverInfo());
            return database;
        } catch (SQLException e) {
            database.close();
            throw new StartupException("Storage: " + e.getMessage(), e);
        }
    }

    private void registerListeners(Listener... listeners) {
        for (Listener listener : listeners) {
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        }
    }

    /**
     * Reloads config.yml, messages, knockback profiles, kits, arenas and the lobby position. Files are read off the
     * main thread; the new state is applied on the main thread. The returned future always completes on the main
     * thread and never exceptionally.
     */
    public CompletableFuture<ReloadResult> reload() {
        if (!reloading.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(new ReloadResult.Busy());
        }
        long started = System.nanoTime();
        return CompletableFuture.supplyAsync(() -> {
            try {
                return configService.load();
            } catch (ConfigException e) {
                throw new CompletionException(e);
            }
        }, scheduler.asyncExecutor()).thenComposeAsync(loaded -> {
            ReloadResult.Success applied = apply(loaded);
            CompletableFuture<Void> lobby = services.lobby().reload(scheduler.syncExecutor())
                    .thenCombine(services.holograms().reload(), (first, second) -> null);
            return services.kits().load().thenCombine(services.arenas().reload(), (kitWarnings, arenaWarnings) -> {
                List<String> warnings = new ArrayList<>(kitWarnings);
                warnings.addAll(arenaWarnings);
                return warnings;
            }).thenCombine(lobby, (warnings, ignored) -> {
                warnings.forEach(log::warn);
                long millis = (System.nanoTime() - started) / 1_000_000;
                log.info("Reloaded config, messages, menus, hotbar, kits, arenas, lobby and holograms in " + millis + " ms");
                return (ReloadResult) new ReloadResult.Success(millis, applied.warnings() + warnings.size(),
                        applied.restartRequired());
            });
        }, scheduler.syncExecutor()).handleAsync((result, error) -> {
            reloading.set(false);
            if (error == null) {
                return result;
            }
            Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
            if (cause instanceof ConfigException) {
                log.warn("Reload failed: " + cause.getMessage());
            } else {
                log.error("Reload failed unexpectedly", cause);
            }
            return new ReloadResult.Failure(String.valueOf(cause.getMessage()));
        }, scheduler.syncExecutor());
    }

    private ReloadResult.Success apply(LoadedConfig loaded) {
        loaded.warnings().forEach(log::warn);
        List<String> restartRequired = new ArrayList<>();
        if (!loaded.config().storage().equals(database.settings())) {
            restartRequired.add("storage");
        }
        if (!loaded.config().arenas().equals(services.arenas().settings())) {
            restartRequired.add("arenas");
        }
        config.set(loaded.config());
        ranked.set(loaded.ranked());
        services.ratings().apply();
        services.queues().apply();
        messages.apply(loaded.messages());
        services.menus().apply(loaded.menus());
        services.hotbar().set(loaded.hotbar());
        Bukkit.getOnlinePlayers().forEach(services.lobby()::refreshHotbar);
        services.lobby().applyWorldRules();
        services.web().apply(loaded.config().web());
        services.kits().setKnockbackProfiles(loaded.knockback());
        log.setDebugCategories(loaded.config().debug().active());
        return new ReloadResult.Success(0, loaded.warnings().size(), List.copyOf(restartRequired));
    }

    /**
     * Stops every service in reverse start order: running matches are aborted (and recorded), everyone returns to
     * the lobby, then the arenas and the storage shut down.
     */
    void shutdown() {
        Runnable placeholders = services.placeholders().get();
        if (placeholders != null) {
            placeholders.run();
        }
        services.web().stop();
        services.holograms().shutdown();
        services.parties().shutdown();
        services.clanWars().shutdown();
        services.events().shutdown();
        services.clans().shutdown();
        services.scoreboards().shutdown();
        services.queues().shutdown();
        services.duels().shutdown();
        services.matches().shutdown();
        services.bots().shutdown();
        services.states().endAll();
        services.arenaDrafts().shutdown();
        services.arenas().shutdown();
        scheduler.cancelAll();
        plugin.getServer().getServicesManager().unregisterAll(plugin);
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) {
                log.warn("File writes did not finish within 10s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        database.close();
    }

    public KumiteLogger log() {
        return log;
    }

    public BuildInfo buildInfo() {
        return buildInfo;
    }

    public MessageService messages() {
        return messages;
    }

    public KumiteConfig config() {
        return config.get();
    }

    public Database database() {
        return database;
    }
}
