package gg.kumite.paper.storage;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Database connection settings from config.yml.
 *
 * @param type        database type
 * @param sqliteFile  absolute path of the SQLite file (only used for {@link StorageType#SQLITE})
 * @param host        server host (MySQL/MariaDB)
 * @param port        server port (MySQL/MariaDB)
 * @param database    database/schema name (MySQL/MariaDB)
 * @param username    user (MySQL/MariaDB)
 * @param password    password (MySQL/MariaDB)
 * @param tablePrefix prefix for every table and index name
 * @param properties  extra JDBC properties, override Kumite's defaults
 * @param pool        connection pool settings (MySQL/MariaDB)
 */
public record StorageSettings(
        StorageType type,
        Path sqliteFile,
        String host,
        int port,
        String database,
        String username,
        String password,
        String tablePrefix,
        Map<String, String> properties,
        Pool pool
) {

    private static final Pattern PREFIX = Pattern.compile("[A-Za-z0-9_]{0,32}");

    public StorageSettings {
        if (!PREFIX.matcher(tablePrefix).matches()) {
            throw new IllegalArgumentException(
                    "Invalid table prefix '" + tablePrefix + "': use up to 32 letters, digits or underscores");
        }
        properties = Map.copyOf(properties);
    }

    /** Human-readable description without secrets, e.g. {@code SQLite (kumite.db)}. */
    public String describe() {
        return switch (type) {
            case SQLITE -> "SQLite (" + sqliteFile.getFileName() + ")";
            case MYSQL, MARIADB -> type.displayName() + " (" + host + ":" + port + "/" + database + ")";
        };
    }

    /**
     * Connection pool settings. SQLite always uses exactly one connection.
     *
     * @param maximumPoolSize   maximum open connections
     * @param minimumIdle       connections kept open when idle
     * @param connectionTimeout how long to wait for a free connection
     * @param maxLifetime       connections are recycled after this time
     */
    public record Pool(int maximumPoolSize, int minimumIdle, Duration connectionTimeout, Duration maxLifetime) {

        public Pool {
            if (maximumPoolSize < 1) {
                throw new IllegalArgumentException("maximum-pool-size must be at least 1");
            }
            minimumIdle = Math.clamp(minimumIdle, 0, maximumPoolSize);
        }
    }
}
