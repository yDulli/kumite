package gg.kumite.paper;

import gg.kumite.api.KumiteApi;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.paper.command.KumiteCommand;
import gg.kumite.paper.config.ConfigException;
import gg.kumite.paper.config.ConfigService;
import gg.kumite.paper.config.KumiteConfig;
import gg.kumite.paper.config.LoadedConfig;
import gg.kumite.paper.message.MessageService;
import gg.kumite.paper.scheduler.BukkitTaskScheduler;
import gg.kumite.paper.scheduler.PaperScheduler;
import gg.kumite.paper.storage.Database;
import gg.kumite.paper.storage.MigrationRunner;
import gg.kumite.paper.storage.Migrations;
import gg.kumite.paper.storage.StorageSettings;
import gg.kumite.paper.util.BundledResources;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.plugin.ServicePriority;

/**
 * Composition root: creates and wires every service on startup and tears them down on shutdown.
 * No service is static; everything is passed in through constructors.
 */
public final class KumiteRuntime {

    private final KumitePlugin plugin;
    private final KumiteLogger log;
    private final BuildInfo buildInfo;
    private final PaperScheduler scheduler;
    private final ConfigService configService;
    private final MessageService messages;
    private final Database database;
    private final AtomicBoolean reloading = new AtomicBoolean();
    private volatile KumiteConfig config;

    private KumiteRuntime(KumitePlugin plugin, KumiteLogger log, BuildInfo buildInfo, PaperScheduler scheduler,
                          ConfigService configService, MessageService messages, Database database,
                          KumiteConfig config) {
        this.plugin = plugin;
        this.log = log;
        this.buildInfo = buildInfo;
        this.scheduler = scheduler;
        this.configService = configService;
        this.messages = messages;
        this.database = database;
        this.config = config;
    }

    /**
     * Starts Kumite. Runs on the main thread during server startup, so the blocking config and database
     * initialisation is acceptable here (no player is online and no tick is delayed).
     */
    static KumiteRuntime start(KumitePlugin plugin) throws StartupException {
        long started = System.nanoTime();
        KumiteLogger log = new KumiteLogger(plugin.getLogger());
        BuildInfo buildInfo = BuildInfo.load(KumiteRuntime.class.getClassLoader());
        BundledResources resources = new BundledResources(KumiteRuntime.class.getClassLoader());

        ConfigService configService = new ConfigService(plugin.getDataFolder().toPath(), resources, log);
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
        PaperScheduler scheduler = new BukkitTaskScheduler(plugin);
        MessageService messages = new MessageService(loaded.messages());

        KumiteRuntime runtime = new KumiteRuntime(plugin, log, buildInfo, scheduler, configService, messages,
                database, config);
        runtime.registerCommands();
        plugin.getServer().getServicesManager()
                .register(KumiteApi.class, new KumiteApiImpl(buildInfo.version()), plugin,
                        ServicePriority.Normal);

        long millis = (System.nanoTime() - started) / 1_000_000;
        log.info("Kumite " + buildInfo.version() + " ready in " + millis + " ms · language " + messages.language()
                + " · Practice, perfected.");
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

    private void registerCommands() {
        KumiteCommand command = new KumiteCommand(this);
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build(), "Manage Kumite", List.of()));
    }

    /**
     * Reloads config.yml and the message file. Files are read off the main thread; the new state is applied on
     * the main thread. The returned future always completes on the main thread and never exceptionally.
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
        }, scheduler.asyncExecutor()).handleAsync((loaded, error) -> {
            try {
                if (error != null) {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause()
                            : error;
                    if (!(cause instanceof ConfigException)) {
                        log.error("Reload failed unexpectedly", cause);
                    } else {
                        log.warn("Reload failed: " + cause.getMessage());
                    }
                    return new ReloadResult.Failure(cause.getMessage());
                }
                return apply(loaded, started);
            } finally {
                reloading.set(false);
            }
        }, scheduler.syncExecutor());
    }

    private ReloadResult apply(LoadedConfig loaded, long started) {
        loaded.warnings().forEach(log::warn);
        List<String> restartRequired = new ArrayList<>();
        if (!loaded.config().storage().equals(database.settings())) {
            restartRequired.add("storage");
        }
        config = loaded.config();
        messages.apply(loaded.messages());
        log.setDebugCategories(config.debug().active());
        long millis = (System.nanoTime() - started) / 1_000_000;
        log.info("Reloaded config and messages in " + millis + " ms");
        return new ReloadResult.Success(millis, loaded.warnings().size(), List.copyOf(restartRequired));
    }

    /** Stops every service in reverse start order. */
    void shutdown() {
        scheduler.cancelAll();
        plugin.getServer().getServicesManager().unregisterAll(plugin);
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
