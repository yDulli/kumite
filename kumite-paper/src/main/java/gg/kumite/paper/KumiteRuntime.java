package gg.kumite.paper;

import gg.kumite.api.KumiteApi;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.arena.ArenaCommands;
import gg.kumite.paper.arena.ArenaDraftService;
import gg.kumite.paper.arena.ArenaListener;
import gg.kumite.paper.arena.ArenaService;
import gg.kumite.paper.arena.ArenaTestService;
import gg.kumite.paper.command.KumiteCommand;
import gg.kumite.paper.config.ConfigException;
import gg.kumite.paper.config.ConfigService;
import gg.kumite.paper.config.KumiteConfig;
import gg.kumite.paper.config.LoadedConfig;
import gg.kumite.paper.kit.KitCommands;
import gg.kumite.paper.kit.KitEditor;
import gg.kumite.paper.kit.KitLayoutService;
import gg.kumite.paper.kit.KitService;
import gg.kumite.paper.menu.MenuListener;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.player.PlayerListener;
import gg.kumite.paper.player.PlayerStateService;
import gg.kumite.paper.scheduler.BukkitTaskScheduler;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.Database;
import gg.kumite.paper.storage.KitLayoutRepository;
import gg.kumite.paper.storage.MigrationRunner;
import gg.kumite.paper.storage.Migrations;
import gg.kumite.paper.storage.PlayerRepository;
import gg.kumite.paper.storage.StorageSettings;
import gg.kumite.paper.util.BundledResources;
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
import org.bukkit.Bukkit;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;

/**
 * Composition root: creates and wires every service on startup and tears them down in reverse order on shutdown.
 * No service is static; everything is passed in through constructors.
 */
public final class KumiteRuntime {

    private final KumitePlugin plugin;
    private final KumiteLogger log;
    private final BuildInfo buildInfo;
    private final ConfigService configService;
    private final MessageService messages;
    private final Database database;
    private final ExecutorService io;
    private final PaperScheduler scheduler;
    private final PlayerStateService states;
    private final KitService kits;
    private final ArenaService arenas;
    private final ArenaDraftService arenaDrafts;
    private final AtomicBoolean reloading = new AtomicBoolean();
    private volatile KumiteConfig config;

    private KumiteRuntime(KumitePlugin plugin, KumiteLogger log, BuildInfo buildInfo, ConfigService configService,
                          MessageService messages, Database database, ExecutorService io, PaperScheduler scheduler,
                          PlayerStateService states, KitService kits, ArenaService arenas,
                          ArenaDraftService arenaDrafts, KumiteConfig config) {
        this.plugin = plugin;
        this.log = log;
        this.buildInfo = buildInfo;
        this.configService = configService;
        this.messages = messages;
        this.database = database;
        this.io = io;
        this.scheduler = scheduler;
        this.states = states;
        this.kits = kits;
        this.arenas = arenas;
        this.arenaDrafts = arenaDrafts;
        this.config = config;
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
        KumiteConfig config = loaded.config();
        log.setDebugCategories(config.debug().active());

        Database database = openDatabase(config.storage(), resources, log);
        ExecutorService io = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Kumite-IO");
            thread.setDaemon(true);
            return thread;
        });
        PaperScheduler scheduler = new BukkitTaskScheduler(plugin);
        MessageService messages = new MessageService(loaded.messages());
        PlayerStateService states = new PlayerStateService();

        PlayerRepository players = new PlayerRepository(database);
        KitLayoutService layouts = new KitLayoutService(new KitLayoutRepository(database, players), log);
        KitService kits = new KitService(dataFolder, io, scheduler, log);
        kits.setKnockbackProfiles(loaded.knockback());
        kits.loadBlocking().forEach(log::warn);
        KitEditor editor = new KitEditor(kits, layouts, states, messages, log);
        KitCommands kitCommands = new KitCommands(kits, layouts, editor, messages, log);

        ArenaService arenas = new ArenaService(plugin, config.arenas(), dataFolder, io, scheduler, log);
        try {
            arenas.start().forEach(log::warn);
        } catch (IOException e) {
            database.close();
            throw new StartupException("Arena world: " + e.getMessage(), e);
        }
        ArenaDraftService arenaDrafts = new ArenaDraftService(plugin, arenas, messages, scheduler, log);
        ArenaTestService arenaTests = new ArenaTestService(arenas, states, messages, log);
        ArenaCommands arenaCommands = new ArenaCommands(arenas, arenaDrafts, arenaTests, messages, log);

        KumiteRuntime runtime = new KumiteRuntime(plugin, log, buildInfo, configService, messages, database, io,
                scheduler, states, kits, arenas, arenaDrafts, config);
        runtime.registerListeners(
                new MenuListener(),
                new PlayerListener(players, layouts, states, log),
                new ArenaListener(arenas, messages),
                arenaDrafts);
        KumiteCommand kumite = new KumiteCommand(runtime, List.of(kitCommands.admin(), arenaCommands.admin()));
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(kumite.build(), "Manage Kumite", List.of());
            event.registrar().register(kitCommands.kitEditor(), "Arrange your kit items", List.of());
        });
        plugin.getServer().getServicesManager()
                .register(KumiteApi.class, new KumiteApiImpl(buildInfo.version()), plugin, ServicePriority.Normal);
        // Players who were online during a /reload still need their data.
        Bukkit.getOnlinePlayers().forEach(player -> layouts.load(player.getUniqueId()));
        arenas.warmAll();

        long millis = (System.nanoTime() - started) / 1_000_000;
        log.info("Kumite " + buildInfo.version() + " ready in " + millis + " ms · " + kits.kits().size() + " kit(s) · "
                + arenas.arenas().size() + " arena(s) · language " + messages.language() + " · Practice, perfected.");
        return runtime;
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
     * Reloads config.yml, messages, knockback profiles, kits and arenas. Files are read off the main thread; the new
     * state is applied on the main thread. The returned future always completes on the main thread and never
     * exceptionally.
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
            return kits.load().thenCombine(arenas.reload(), (kitWarnings, arenaWarnings) -> {
                List<String> warnings = new ArrayList<>(kitWarnings);
                warnings.addAll(arenaWarnings);
                warnings.forEach(log::warn);
                long millis = (System.nanoTime() - started) / 1_000_000;
                log.info("Reloaded config, messages, kits and arenas in " + millis + " ms");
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
        if (!loaded.config().arenas().equals(arenas.settings())) {
            restartRequired.add("arenas");
        }
        config = loaded.config();
        messages.apply(loaded.messages());
        kits.setKnockbackProfiles(loaded.knockback());
        log.setDebugCategories(config.debug().active());
        return new ReloadResult.Success(0, loaded.warnings().size(), List.copyOf(restartRequired));
    }

    /** Stops every service in reverse start order. */
    void shutdown() {
        states.endAll();
        arenaDrafts.shutdown();
        arenas.shutdown();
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
        return config;
    }

    public Database database() {
        return database;
    }
}
