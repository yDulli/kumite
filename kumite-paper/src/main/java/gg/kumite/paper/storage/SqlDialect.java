package gg.kumite.paper.storage;

import java.util.List;
import java.util.stream.Collectors;

/**
 * SQL flavour. MySQL and MariaDB share one dialect; each dialect has its own migration folder.
 */
public enum SqlDialect {
    SQLITE("sqlite"),
    MYSQL("mysql");

    private final String id;

    SqlDialect(String id) {
        this.id = id;
    }

    /** Folder name below {@code db/migration/}. */
    public String id() {
        return id;
    }

    /**
     * Builds an insert-or-update statement with one {@code ?} per column.
     *
     * @param table   full table name
     * @param columns all inserted columns
     * @param keys    primary key columns (conflict target)
     * @param updates columns overwritten when the row exists
     */
    public String upsert(String table, List<String> columns, List<String> keys, List<String> updates) {
        String insert = "INSERT INTO " + table + " (" + String.join(", ", columns) + ") VALUES ("
                + columns.stream().map(column -> "?").collect(Collectors.joining(", ")) + ")";
        return switch (this) {
            case SQLITE -> insert + " ON CONFLICT (" + String.join(", ", keys) + ") DO UPDATE SET "
                    + updates.stream().map(column -> column + " = excluded." + column).collect(Collectors.joining(", "));
            case MYSQL -> insert + " ON DUPLICATE KEY UPDATE "
                    + updates.stream().map(column -> column + " = VALUES(" + column + ")").collect(Collectors.joining(", "));
        };
    }
}
