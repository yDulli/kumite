package gg.kumite.paper.storage;

import java.util.Locale;
import java.util.Optional;

/**
 * Supported databases.
 */
public enum StorageType {
    SQLITE("SQLite", SqlDialect.SQLITE, "org.sqlite.JDBC"),
    MYSQL("MySQL", SqlDialect.MYSQL, "com.mysql.cj.jdbc.Driver"),
    MARIADB("MariaDB", SqlDialect.MYSQL, "org.mariadb.jdbc.Driver");

    private final String displayName;
    private final SqlDialect dialect;
    private final String driverClass;

    StorageType(String displayName, SqlDialect dialect, String driverClass) {
        this.displayName = displayName;
        this.dialect = dialect;
        this.driverClass = driverClass;
    }

    public String displayName() {
        return displayName;
    }

    public SqlDialect dialect() {
        return dialect;
    }

    public String driverClass() {
        return driverClass;
    }

    /** Lower-case identifier used in config.yml. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<StorageType> byId(String id) {
        for (StorageType type : values()) {
            if (type.id().equalsIgnoreCase(id.strip())) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
