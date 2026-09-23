package gg.kumite.paper.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Connection pool plus a dedicated executor for all database work.
 *
 * <p>All gameplay code accesses the database through {@link #supplyAsync(SqlFunction)}; results are handed back
 * to the main thread via the scheduler. {@link #withConnection(SqlFunction)} blocks and is reserved for startup.
 */
public final class Database implements AutoCloseable {

    private static final long SHUTDOWN_TIMEOUT_SECONDS = 10;

    // Recommended defaults for MySQL Connector/J; users can override them via storage.properties.
    private static final Map<String, String> MYSQL_DEFAULTS = Map.of(
            "cachePrepStmts", "true",
            "prepStmtCacheSize", "250",
            "prepStmtCacheSqlLimit", "2048",
            "useServerPrepStmts", "true",
            "rewriteBatchedStatements", "true",
            "cacheServerConfiguration", "true",
            "elideSetAutoCommits", "true",
            "maintainTimeStats", "false",
            "characterEncoding", "UTF-8");

    private final StorageSettings settings;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;
    private final KumiteLogger log;
    private final String serverInfo;

    private Database(StorageSettings settings, HikariDataSource dataSource, ExecutorService executor,
                     KumiteLogger log, String serverInfo) {
        this.settings = settings;
        this.dataSource = dataSource;
        this.executor = executor;
        this.log = log;
        this.serverInfo = serverInfo;
    }

    /**
     * Opens the pool and verifies that a connection can be established.
     *
     * @throws SQLException with a readable message if the database is unreachable
     */
    public static Database open(StorageSettings settings, KumiteLogger log) throws SQLException {
        if (settings.type() == StorageType.SQLITE) {
            createParentDirectory(settings.sqliteFile());
        }
        HikariDataSource dataSource;
        try {
            dataSource = new HikariDataSource(createConfig(settings));
        } catch (RuntimeException e) {
            throw new SQLException("Could not connect to " + settings.describe() + ": " + rootMessage(e), e);
        }
        String serverInfo;
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            serverInfo = meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion()
                    + " via " + meta.getDriverName() + " " + meta.getDriverVersion();
        } catch (SQLException e) {
            dataSource.close();
            throw e;
        }
        log.debug(DebugCategory.STORAGE, () -> "Connected to " + serverInfo + " (driver loaded from "
                + driverSource(settings.type()) + ")");

        int threads = settings.type() == StorageType.SQLITE ? 1 : settings.pool().maximumPoolSize();
        AtomicInteger counter = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "Kumite-DB-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        return new Database(settings, dataSource, executor, log, serverInfo);
    }

    static HikariConfig createConfig(StorageSettings settings) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("Kumite-" + settings.type().displayName());
        config.setDriverClassName(settings.type().driverClass());
        config.setConnectionTimeout(settings.pool().connectionTimeout().toMillis());
        config.setMaxLifetime(settings.pool().maxLifetime().toMillis());
        switch (settings.type()) {
            case SQLITE -> {
                config.setJdbcUrl("jdbc:sqlite:" + settings.sqliteFile().toAbsolutePath());
                // SQLite allows one writer at a time; a single connection avoids SQLITE_BUSY entirely.
                config.setMaximumPoolSize(1);
                config.setMinimumIdle(1);
                config.addDataSourceProperty("foreign_keys", "true");
                config.addDataSourceProperty("journal_mode", "WAL");
                config.addDataSourceProperty("synchronous", "NORMAL");
                config.addDataSourceProperty("busy_timeout", "5000");
            }
            case MYSQL, MARIADB -> {
                String scheme = settings.type() == StorageType.MYSQL ? "mysql" : "mariadb";
                config.setJdbcUrl("jdbc:" + scheme + "://" + settings.host() + ":" + settings.port() + "/"
                        + settings.database());
                config.setUsername(settings.username());
                config.setPassword(settings.password());
                config.setMaximumPoolSize(settings.pool().maximumPoolSize());
                config.setMinimumIdle(settings.pool().minimumIdle());
                if (settings.type() == StorageType.MYSQL) {
                    MYSQL_DEFAULTS.forEach(config::addDataSourceProperty);
                }
            }
        }
        settings.properties().forEach(config::addDataSourceProperty);
        return config;
    }

    public StorageSettings settings() {
        return settings;
    }

    public SqlDialect dialect() {
        return settings.type().dialect();
    }

    /** Full table name including the configured prefix. */
    public String table(String name) {
        return settings.tablePrefix() + name;
    }

    /** Database product and driver, e.g. {@code SQLite 3.53.0 via SQLite JDBC 3.53.4.0}. */
    public String serverInfo() {
        return serverInfo;
    }

    /** Executor reserved for database work. */
    public Executor executor() {
        return executor;
    }

    /** Runs database work on the database executor. */
    public <T> CompletableFuture<T> supplyAsync(SqlFunction<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return withConnection(work);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    /** Runs database work on the calling thread. Blocks: only for startup and the database executor itself. */
    public <T> T withConnection(SqlFunction<T> work) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return work.apply(connection);
        }
    }

    /** Waits for queued database work to finish (bounded), then closes the pool. */
    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("Database work did not finish within " + SHUTDOWN_TIMEOUT_SECONDS + "s, forcing shutdown");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        dataSource.close();
    }

    private static void createParentDirectory(Path file) throws SQLException {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new SQLException("Could not create directory for " + file + ": " + e.getMessage(), e);
        }
    }

    private static String driverSource(StorageType type) {
        try {
            Class<?> driver = Class.forName(type.driverClass(), false, HikariConfig.class.getClassLoader());
            var source = driver.getProtectionDomain().getCodeSource();
            return source == null ? "unknown" : source.getLocation().toString();
        } catch (ReflectiveOperationException | SecurityException e) {
            return "unknown";
        }
    }

    private static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }
}
