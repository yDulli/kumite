package gg.kumite.paper.storage;

import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies pending {@link Migration}s and records them in {@code <prefix>schema_migrations}.
 *
 * <p>Each migration runs in its own transaction. SQLite rolls back DDL on failure; MySQL/MariaDB commit DDL
 * implicitly, so a failed migration there may be partially applied (keep migrations small).
 *
 * <p>SQL files may contain several statements, each terminated by {@code ;} at the end of a line, and
 * {@code --} line comments. {@code {prefix}} is replaced with the configured table prefix.
 */
public final class MigrationRunner {

    /** Loads the SQL text of a migration resource. */
    @FunctionalInterface
    public interface SqlSource {
        String read(String path) throws IOException;
    }

    /**
     * Outcome of a migration run.
     *
     * @param applied        migrations applied in this run
     * @param schemaVersion  schema version after the run
     */
    public record Result(List<Migration> applied, int schemaVersion) {
    }

    private final SqlDialect dialect;
    private final String tablePrefix;
    private final SqlSource source;
    private final KumiteLogger log;

    public MigrationRunner(SqlDialect dialect, String tablePrefix, SqlSource source, KumiteLogger log) {
        this.dialect = dialect;
        this.tablePrefix = tablePrefix;
        this.source = source;
        this.log = log;
    }

    /**
     * Applies all pending migrations.
     *
     * @throws MigrationException if a migration fails or the database is newer than this build
     */
    public Result migrate(Connection connection, List<Migration> migrations) throws SQLException {
        String table = tablePrefix + "schema_migrations";
        ensureHistoryTable(connection, table);
        Map<Integer, String> applied = appliedChecksums(connection, table);

        int latestKnown = migrations.stream().mapToInt(Migration::version).max().orElse(0);
        int latestApplied = applied.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (latestApplied > latestKnown) {
            throw new MigrationException("The database schema (version " + latestApplied
                    + ") is newer than this Kumite build supports (version " + latestKnown
                    + "). Update Kumite or restore a backup.");
        }

        List<Migration> done = new ArrayList<>();
        for (Migration migration : migrations) {
            String sql = load(migration);
            String checksum = checksum(sql);
            String recorded = applied.get(migration.version());
            if (recorded != null) {
                if (!recorded.equals(checksum)) {
                    log.warn("Migration V" + migration.version() + " (" + migration.name()
                            + ") was changed after it had been applied. The database was not modified.");
                }
                continue;
            }
            apply(connection, table, migration, sql, checksum);
            done.add(migration);
        }
        int schemaVersion = Math.max(latestApplied, done.stream().mapToInt(Migration::version).max().orElse(0));
        return new Result(List.copyOf(done), schemaVersion);
    }

    private void ensureHistoryTable(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS " + table + " ("
                    + "version INT NOT NULL PRIMARY KEY, "
                    + "name VARCHAR(128) NOT NULL, "
                    + "checksum CHAR(64) NOT NULL, "
                    + "applied_at BIGINT NOT NULL, "
                    + "execution_ms BIGINT NOT NULL)");
        }
    }

    private static Map<Integer, String> appliedChecksums(Connection connection, String table) throws SQLException {
        Map<Integer, String> applied = new LinkedHashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT version, checksum FROM " + table + " ORDER BY version")) {
            while (rows.next()) {
                applied.put(rows.getInt(1), rows.getString(2));
            }
        }
        return applied;
    }

    private void apply(Connection connection, String table, Migration migration, String sql, String checksum)
            throws SQLException {
        long started = System.nanoTime();
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            for (String statementSql : statements(sql.replace("{prefix}", tablePrefix))) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute(statementSql);
                }
            }
            long elapsedMs = (System.nanoTime() - started) / 1_000_000;
            try (PreparedStatement insert = connection.prepareStatement("INSERT INTO " + table
                    + " (version, name, checksum, applied_at, execution_ms) VALUES (?, ?, ?, ?, ?)")) {
                insert.setInt(1, migration.version());
                insert.setString(2, migration.name());
                insert.setString(3, checksum);
                insert.setLong(4, System.currentTimeMillis());
                insert.setLong(5, elapsedMs);
                insert.executeUpdate();
            }
            connection.commit();
            log.debug(DebugCategory.STORAGE,
                    () -> "Applied migration V" + migration.version() + " (" + migration.name() + ") in " + elapsedMs + " ms");
        } catch (SQLException e) {
            rollbackQuietly(connection, e);
            throw new MigrationException("Migration V" + migration.version() + " (" + migration.name()
                    + ") failed: " + e.getMessage(), e);
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private String load(Migration migration) throws MigrationException {
        String path = migration.resourcePath(dialect);
        try {
            return source.read(path).replace("\r\n", "\n").strip();
        } catch (IOException e) {
            throw new MigrationException("Missing migration file " + path, e);
        }
    }

    /** Splits a migration file into single statements. */
    static List<String> statements(String sql) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : sql.split("\n")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            current.append(line).append('\n');
            if (trimmed.endsWith(";")) {
                String statement = current.toString().strip();
                statements.add(statement.substring(0, statement.length() - 1).strip());
                current.setLength(0);
            }
        }
        if (!current.toString().isBlank()) {
            statements.add(current.toString().strip());
        }
        return statements;
    }

    static String checksum(String sql) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(sql.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    private static void rollbackQuietly(Connection connection, SQLException cause) {
        try {
            connection.rollback();
        } catch (SQLException rollbackError) {
            cause.addSuppressed(rollbackError);
        }
    }

    /** A migration could not be applied. */
    public static final class MigrationException extends SQLException {

        private static final long serialVersionUID = 1L;

        public MigrationException(String message) {
            super(message);
        }

        public MigrationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
